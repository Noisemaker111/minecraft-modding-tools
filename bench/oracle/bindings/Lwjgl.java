import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.*;
import java.lang.constant.MethodTypeDesc;
import java.util.*;

/**
 * LWJGL's whole C surface, read from LWJGL's own bytecode. Nothing is typed by hand:
 * <ul>
 * <li>{@code gl}: a native GL method is the GL function of the same name (without the {@code n} of the raw form).
 * <li>{@code jni}: any other native method is exported by LWJGL's own library under its JNI name.
 * <li>{@code fnptr}: a Java method that loads a function address (a {@code Functions} or {@code Capabilities}
 *     field) and hands it to {@code org.lwjgl.system.JNI} calls that C function with the invoker's signature.
 * <li>{@code dyncall}: the {@code JNI.invoke*} shapes themselves, last parameter the function address.
 * </ul>
 * A native parameter is marked a pointer when some caller in its class passes it an off-heap address
 * ({@code memAddress}, {@code address()}).
 */
final class Lwjgl {
    static final class Binding {
        String owner, name, desc, kind, symbol, cdesc;
        long pointers;
    }

    private record V(String fn, boolean ptr, int size) {
        static final V ONE = new V(null, false, 1), TWO = new V(null, false, 2), PTR = new V(null, true, 2);
        static V of(int size) { return size == 2 ? TWO : ONE; }
    }

    private final Census census;
    final List<Binding> bindings = new ArrayList<>();
    final Set<String> capabilityNames = new HashSet<>();
    private final Map<String, Long> pointerArgs = new HashMap<>();
    private final Map<String, Map<String, String>> functionFields = new HashMap<>();

    Lwjgl(Census census) {
        this.census = census;
    }

    void scan() {
        List<String> names = census.appIndex.keySet().stream().filter(n -> n.startsWith("org/lwjgl/")).sorted().toList();
        Set<String> seen = new HashSet<>();
        for (String name : names) {
            Census.Info info = census.info(name);
            if (info == null) continue;
            if (name.equals("org/lwjgl/opengl/GLCapabilities") || name.equals("org/lwjgl/opengles/GLESCapabilities"))
                for (FieldModel f : info.model.fields())
                    if (f.fieldType().stringValue().equals("J")) capabilityNames.add(f.fieldName().stringValue());
            for (MethodModel m : info.model.methods()) {
                String mn = m.methodName().stringValue(), desc = m.methodType().stringValue();
                if ((m.flags().flagsMask() & ClassFile.ACC_NATIVE) != 0) {
                    add(seen, nativeBinding(info, mn, desc));
                } else if (m.code().isPresent()) {
                    interpret(info, m.code().get(), mn, desc, seen);
                }
            }
        }
        for (Binding b : bindings) b.pointers = pointerArgs.getOrDefault(b.owner + "." + b.name + b.desc, 0L);
    }

    private void add(Set<String> seen, Binding b) {
        if (seen.add(b.owner + "." + b.name + b.desc)) bindings.add(b);
    }

    private Binding nativeBinding(Census.Info info, String name, String desc) {
        Binding b = new Binding();
        b.owner = info.name;
        b.name = name;
        b.desc = desc;
        b.cdesc = desc;
        if (info.name.equals("org/lwjgl/system/JNI")) {
            b.kind = "dyncall";
            b.symbol = "";
            int close = desc.indexOf(')');
            b.cdesc = desc.substring(0, close - 1) + desc.substring(close); // drop the trailing function address
        } else if ((info.name.startsWith("org/lwjgl/opengl/") || info.name.startsWith("org/lwjgl/opengles/"))
                && (name.startsWith("gl") || name.startsWith("ngl"))) {
            b.kind = "gl";
            b.symbol = name.startsWith("n") ? name.substring(1) : name;
        } else {
            b.kind = "jni";
            boolean overloaded = info.model.methods().stream()
                    .filter(m -> m.methodName().stringValue().equals(name) && (m.flags().flagsMask() & ClassFile.ACC_NATIVE) != 0)
                    .count() > 1;
            b.symbol = "Java_" + mangle(info.name) + "_" + mangle(name)
                    + (overloaded ? "__" + mangle(desc.substring(1, desc.indexOf(')'))) : "");
        }
        return b;
    }

    static String mangle(String s) {
        StringBuilder out = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '/' -> out.append('_');
                case '_' -> out.append("_1");
                case ';' -> out.append("_2");
                case '[' -> out.append("_3");
                case '$' -> out.append("_00024");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** Field name -> C symbol for a class of function addresses: the string its initializer looks up for each field. */
    private Map<String, String> fields(String owner) {
        return functionFields.computeIfAbsent(owner, o -> {
            Map<String, String> out = new HashMap<>();
            Census.Info info = census.info(o);
            if (info == null) return out;
            MethodModel clinit = info.methods.get("<clinit>()V");
            if (clinit == null || clinit.code().isEmpty()) return out;
            String last = null;
            for (CodeElement e : clinit.code().get()) {
                if (e instanceof ConstantInstruction c && c.constantValue() instanceof String s) last = s;
                else if (e instanceof FieldInstruction f && f.opcode() == Opcode.PUTSTATIC && last != null) {
                    out.put(f.name().stringValue(), last);
                    last = null;
                }
            }
            return out;
        });
    }

    private static int width(char type) {
        return type == 'J' || type == 'D' ? 2 : 1;
    }

    /** One linear pass over a method's operand stack, carrying which values are function addresses or pointers. */
    private void interpret(Census.Info info, CodeModel code, String name, String desc, Set<String> seen) {
        List<V> stack = new ArrayList<>();
        Map<Integer, V> locals = new HashMap<>();
        Map<Label, List<V>> at = new HashMap<>();
        boolean dead = false;
        for (CodeElement e : code) {
            if (e instanceof LabelTarget target) {
                if (dead) {
                    stack = new ArrayList<>(at.getOrDefault(target.label(), List.of()));
                    dead = false;
                }
                continue;
            }
            if (!(e instanceof Instruction)) continue;
            switch (e) {
                case ConstantInstruction c -> stack.add(V.of(c.typeKind().slotSize()));
                case LoadInstruction l -> stack.add(locals.getOrDefault(l.slot(), V.of(l.typeKind().slotSize())));
                case StoreInstruction s -> locals.put(s.slot(), pop(stack));
                case FieldInstruction f -> {
                    boolean stat = f.opcode() == Opcode.GETSTATIC || f.opcode() == Opcode.PUTSTATIC;
                    int w = width(f.type().stringValue().charAt(0));
                    if (f.opcode() == Opcode.GETSTATIC || f.opcode() == Opcode.GETFIELD) {
                        if (!stat) pop(stack);
                        String owner = f.owner().asInternalName(), field = f.name().stringValue(), fn = null;
                        if (f.type().stringValue().equals("J")) {
                            if (stat && owner.endsWith("$Functions")) fn = fields(owner).getOrDefault(field, field);
                            else if (!stat && (owner.contains("Capabilities") || owner.endsWith("$Functions"))) fn = field;
                        }
                        stack.add(fn != null ? new V(fn, false, 2) : field.equals("address") ? V.PTR : V.of(w));
                    } else {
                        pop(stack);
                        if (!stat) pop(stack);
                    }
                }
                case InvokeInstruction i -> {
                    String owner = i.owner().asInternalName(), callee = i.name().stringValue(), d = i.type().stringValue();
                    MethodTypeDesc type = MethodTypeDesc.ofDescriptor(d);
                    V[] args = new V[type.parameterCount()];
                    for (int a = args.length - 1; a >= 0; a--) args[a] = pop(stack);
                    if (i.opcode() != Opcode.INVOKESTATIC) pop(stack);
                    if (owner.equals("org/lwjgl/system/JNI") && args.length > 0 && args[args.length - 1].fn != null) {
                        Binding b = new Binding();
                        b.owner = info.name;
                        b.name = name;
                        b.desc = desc;
                        b.kind = "fnptr";
                        b.symbol = args[args.length - 1].fn;
                        int close = d.indexOf(')');
                        b.cdesc = d.substring(0, close - 1) + d.substring(close);
                        add(seen, b);
                    }
                    if (owner.equals(info.name)) {
                        long mask = 0;
                        for (int a = 0; a < args.length && a < 64; a++) if (args[a].ptr) mask |= 1L << a;
                        if (mask != 0) pointerArgs.merge(owner + "." + callee + d, mask, (x, y) -> x | y);
                    }
                    String ret = type.returnType().descriptorString();
                    if (!ret.equals("V")) {
                        boolean address = ret.equals("J") && (callee.startsWith("memAddress") || callee.equals("address")
                                || callee.equals("memAddressSafe") || callee.equals("addressSafe") || callee.equals("getPointerBuffer"));
                        stack.add(address ? V.PTR : V.of(width(ret.charAt(0))));
                    }
                }
                case InvokeDynamicInstruction d -> {
                    MethodTypeDesc type = d.typeSymbol();
                    for (int a = 0; a < type.parameterCount(); a++) pop(stack);
                    if (!type.returnType().descriptorString().equals("V")) stack.add(V.of(width(type.returnType().descriptorString().charAt(0))));
                }
                case ConvertInstruction c -> {
                    pop(stack);
                    stack.add(V.of(c.toType().slotSize()));
                }
                case OperatorInstruction o -> {
                    Opcode op = o.opcode();
                    String n = op.name();
                    if (n.endsWith("NEG") || op == Opcode.ARRAYLENGTH) {
                        pop(stack);
                        stack.add(V.of(op == Opcode.ARRAYLENGTH ? 1 : o.typeKind().slotSize()));
                    } else {
                        V b = pop(stack), a = pop(stack);
                        boolean compare = n.startsWith("LCMP") || n.startsWith("FCMP") || n.startsWith("DCMP");
                        V r = V.of(compare ? 1 : o.typeKind().slotSize());
                        stack.add(!compare && (a.ptr || b.ptr) && r.size == 2 ? V.PTR : r);
                    }
                }
                case StackInstruction s -> shuffle(stack, s.opcode());
                case NewObjectInstruction n -> stack.add(V.ONE);
                case NewPrimitiveArrayInstruction n -> {
                    pop(stack);
                    stack.add(V.ONE);
                }
                case NewReferenceArrayInstruction n -> {
                    pop(stack);
                    stack.add(V.ONE);
                }
                case NewMultiArrayInstruction n -> {
                    for (int k = 0; k < n.dimensions(); k++) pop(stack);
                    stack.add(V.ONE);
                }
                case TypeCheckInstruction t -> {
                    if (t.opcode() == Opcode.INSTANCEOF) {
                        pop(stack);
                        stack.add(V.ONE);
                    }
                }
                case ArrayLoadInstruction a -> {
                    pop(stack);
                    pop(stack);
                    stack.add(V.of(a.typeKind().slotSize()));
                }
                case ArrayStoreInstruction a -> {
                    pop(stack);
                    pop(stack);
                    pop(stack);
                }
                case MonitorInstruction m -> pop(stack);
                case BranchInstruction b -> {
                    Opcode op = b.opcode();
                    if (op != Opcode.GOTO && op != Opcode.GOTO_W) {
                        pop(stack);
                        if (op.name().startsWith("IF_")) pop(stack);
                    }
                    at.put(b.target(), new ArrayList<>(stack));
                    if (op == Opcode.GOTO || op == Opcode.GOTO_W) dead = true;
                }
                case TableSwitchInstruction t -> {
                    pop(stack);
                    dead = true;
                }
                case LookupSwitchInstruction l -> {
                    pop(stack);
                    dead = true;
                }
                case ReturnInstruction r -> dead = true;
                case ThrowInstruction t -> dead = true;
                default -> {}
            }
        }
    }

    private static V pop(List<V> stack) {
        return stack.isEmpty() ? V.ONE : stack.remove(stack.size() - 1);
    }

    private static void shuffle(List<V> s, Opcode op) {
        switch (op) {
            case POP -> pop(s);
            case POP2 -> {
                if (pop(s).size == 1) pop(s);
            }
            case DUP -> {
                V a = pop(s);
                s.add(a);
                s.add(a);
            }
            case DUP2 -> {
                V a = pop(s);
                if (a.size == 2) {
                    s.add(a);
                    s.add(a);
                } else {
                    V b = pop(s);
                    s.add(b);
                    s.add(a);
                    s.add(b);
                    s.add(a);
                }
            }
            case SWAP -> {
                V a = pop(s), b = pop(s);
                s.add(a);
                s.add(b);
            }
            case DUP_X1 -> {
                V a = pop(s), b = pop(s);
                s.add(a);
                s.add(b);
                s.add(a);
            }
            case DUP_X2, DUP2_X1, DUP2_X2 -> {
                // Rare in LWJGL's wrappers and never between an address and its call: keep the depth right.
                V a = pop(s);
                s.add(a);
                s.add(a);
            }
            default -> {}
        }
    }
}

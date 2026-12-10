import java.nio.charset.StandardCharsets;
import java.util.*;
import org.objectweb.asm.*;

/**
 * Calls a stand-in hooks before the rest of their arguments are worked out (StandinClasses.Before, a stand-in's
 * void name$before(A...)): copies of the call's first arguments are handed to the hook as soon as the code working
 * them out is done, before the code working out the rest runs. A value made in a call's last argument
 * (Registry.register(registry, id, new Block(...))) is made after the call's key is known, and a release that wants
 * that key while the value is made (1.21.2's Block and Item read it from their properties) gets it there.
 *
 * Found on the class as it is read (points), then written in front of the call site rewriting (Sites): the hook goes in
 * before the instruction after the one that left the last of those arguments on the stack.
 */
final class KeyFirst extends MethodVisitor {

    /** Before the method's instruction number at (as the class reader visits them, from 0), the hook runs. */
    record Point(int at, StandinClasses.Before hook) {}

    final JarPort port;
    final JarPort.Mod mod;
    final Sites sites;
    final List<Point> points;
    int count;

    KeyFirst(JarPort port, JarPort.Mod mod, Sites sites, List<Point> points) {
        super(Opcodes.ASM9, sites);
        this.port = port;
        this.mod = mod;
        this.sites = sites;
        this.points = points;
    }

    /** Each method's points (name + desc), for a class whose code calls a member a stand-in hooks; empty for the rest. */
    static Map<String, List<Point>> points(JarPort port, byte[] bytes) {
        Map<String, List<Point>> out = new HashMap<>();
        Map<String, List<StandinClasses.Before>> befores = port.standIn.befores;
        if (befores.isEmpty()) {
            return out;
        }
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        if (befores.keySet().stream().noneMatch(text::contains)) {
            return out;
        }
        ClassReader reader = new ClassReader(bytes);
        String self = reader.getClassName();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                    return null;
                }
                return new Finder(port, self, access, name, desc, out.computeIfAbsent(name + desc, k -> new ArrayList<>()));
            }
        }, ClassReader.EXPAND_FRAMES);
        out.values().removeIf(List::isEmpty);
        return out;
    }

    /**
     * The stack as the verifier sees it, where each value an instruction leaves on top is marked with that instruction's
     * number. Marks a jump carries are put back where every way in agrees (Marked); a value the ways in disagree on (a
     * ternary's result) is marked where they meet, since from there on it is on top in every one of them.
     */
    static final class Finder extends Marked {

        final JarPort port;
        final List<Point> found;
        final Map<Object, Integer> made = new IdentityHashMap<>();
        int count;
        List<Object> was = List.of(); // the stack before the instruction

        Finder(JarPort port, String owner, int access, String name, String desc, List<Point> found) {
            super(owner, access, name, desc, null);
            this.port = port;
            this.found = found;
        }

        @Override
        boolean marked(Object value) {
            return made.containsKey(value);
        }

        @Override
        public void visitFrame(int type, int nLocal, Object[] local, int nStack, Object[] stack) {
            super.visitFrame(type, nLocal, local, nStack, stack);
            // A top every way in agreed on keeps its mark (Marked put it back); one they disagree on is marked here,
            // and a hook due here goes in before the next instruction, after the frame.
            int top = this.stack == null ? -1 : this.stack.size() - 1;
            if (top >= 0 && !made.containsKey(this.stack.get(top))) {
                was = List.of();
                count--;
                after(false);
            }
        }

        void before() {
            was = stack == null ? List.of() : new ArrayList<>(stack);
        }

        /**
         * Marks the value the instruction left on top, unless it jumped or the top was there before it (a pop's). A value
         * pushed again is marked again: a load gives the very object a store kept in the locals, which still carries the
         * mark of the instruction that first made it, and the hook belongs after the load, not after that one.
         */
        void after(boolean jumped) {
            int top = stack == null ? -1 : stack.size() - 1;
            if (!jumped && top >= 0 && (top >= was.size() || was.get(top) != stack.get(top))) {
                if (stack.get(top) instanceof String type) {
                    String mark = new String(type);
                    stack.set(top, mark);
                    made.put(mark, count);
                }
            }
            count++;
        }

        /** The hook this call has, at the instruction after the one that made the last of the hook's arguments. */
        void call(int opcode, String owner, String name, String desc) {
            if (stack == null) {
                return;
            }
            for (StandinClasses.Before b : port.standIn.befores.getOrDefault(owner, List.of())) {
                if (!b.name().equals(name)) {
                    continue;
                }
                List<Type> params = new ArrayList<>();
                if (opcode != Opcodes.INVOKESTATIC) {
                    params.add(Type.getObjectType(owner));
                }
                params.addAll(Arrays.asList(Type.getArgumentTypes(desc)));
                Type[] hook = Type.getArgumentTypes(b.desc());
                // Copied with dup or dup2: one or two values of one slot each, and at least one argument left to work out.
                if (hook.length < 1 || hook.length > 2 || hook.length >= params.size()) {
                    continue;
                }
                boolean fits = true;
                for (int i = 0; i < hook.length; i++) {
                    Type p = params.get(i);
                    fits &= (p.getSort() == Type.OBJECT || p.getSort() == Type.ARRAY) && port.desc(p.getDescriptor()).equals(hook[i].getDescriptor());
                }
                if (!fits) {
                    continue;
                }
                int rest = 0;
                for (int i = hook.length; i < params.size(); i++) {
                    rest += params.get(i).getSize();
                }
                int last = stack.size() - rest - 1;
                Integer at = last >= hook.length - 1 ? made.get(stack.get(last)) : null;
                if (at != null) {
                    found.add(new Point(at + 1, b));
                    return;
                }
            }
        }

        @Override
        public void visitInsn(int opcode) {
            before();
            super.visitInsn(opcode);
            after(opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN || opcode == Opcodes.ATHROW);
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            before();
            super.visitIntInsn(opcode, operand);
            after(false);
        }

        @Override
        public void visitVarInsn(int opcode, int var) {
            before();
            super.visitVarInsn(opcode, var);
            after(opcode == Opcodes.RET);
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            before();
            super.visitTypeInsn(opcode, type);
            after(false);
        }

        @Override
        public void visitFieldInsn(int opcode, String owner, String name, String desc) {
            before();
            super.visitFieldInsn(opcode, owner, name, desc);
            after(false);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
            call(opcode, owner, name, desc);
            before();
            super.visitMethodInsn(opcode, owner, name, desc, itf);
            after(false);
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String desc, Handle bsm, Object... args) {
            before();
            super.visitInvokeDynamicInsn(name, desc, bsm, args);
            after(false);
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) {
            before();
            super.visitJumpInsn(opcode, label);
            after(true);
        }

        @Override
        public void visitLdcInsn(Object value) {
            before();
            super.visitLdcInsn(value);
            after(false);
        }

        @Override
        public void visitIincInsn(int var, int increment) {
            before();
            super.visitIincInsn(var, increment);
            after(false);
        }

        @Override
        public void visitTableSwitchInsn(int min, int max, Label dflt, Label... labels) {
            before();
            super.visitTableSwitchInsn(min, max, dflt, labels);
            after(true);
        }

        @Override
        public void visitLookupSwitchInsn(Label dflt, int[] keys, Label[] labels) {
            before();
            super.visitLookupSwitchInsn(dflt, keys, labels);
            after(true);
        }

        @Override
        public void visitMultiANewArrayInsn(String desc, int dims) {
            before();
            super.visitMultiANewArrayInsn(desc, dims);
            after(false);
        }
    }

    /** The hooks due before the next instruction, written past the call site rewriting: the hook is the stand-in's own. */
    void next() {
        for (Point p : points) {
            if (p.at() != count) {
                continue;
            }
            StandinClasses.Before b = p.hook();
            int n = Type.getArgumentTypes(b.desc()).length;
            sites.dropped.visitInsn(n == 1 ? Opcodes.DUP : Opcodes.DUP2);
            sites.dropped.visitMethodInsn(Opcodes.INVOKESTATIC, b.standin(), b.name() + StandinClasses.BEFORE, port.oldDesc(b.desc()), false);
            sites.extraStack += n;
            mod.change("call's first arguments handed to a stand-in before the rest are worked out");
        }
        count++;
    }

    @Override
    public void visitInsn(int opcode) {
        next();
        super.visitInsn(opcode);
    }

    @Override
    public void visitIntInsn(int opcode, int operand) {
        next();
        super.visitIntInsn(opcode, operand);
    }

    @Override
    public void visitVarInsn(int opcode, int var) {
        next();
        super.visitVarInsn(opcode, var);
    }

    @Override
    public void visitTypeInsn(int opcode, String type) {
        next();
        super.visitTypeInsn(opcode, type);
    }

    @Override
    public void visitFieldInsn(int opcode, String owner, String name, String desc) {
        next();
        super.visitFieldInsn(opcode, owner, name, desc);
    }

    @Override
    public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
        next();
        super.visitMethodInsn(opcode, owner, name, desc, itf);
    }

    @Override
    public void visitInvokeDynamicInsn(String name, String desc, Handle bsm, Object... args) {
        next();
        super.visitInvokeDynamicInsn(name, desc, bsm, args);
    }

    @Override
    public void visitJumpInsn(int opcode, Label label) {
        next();
        super.visitJumpInsn(opcode, label);
    }

    @Override
    public void visitLdcInsn(Object value) {
        next();
        super.visitLdcInsn(value);
    }

    @Override
    public void visitIincInsn(int var, int increment) {
        next();
        super.visitIincInsn(var, increment);
    }

    @Override
    public void visitTableSwitchInsn(int min, int max, Label dflt, Label... labels) {
        next();
        super.visitTableSwitchInsn(min, max, dflt, labels);
    }

    @Override
    public void visitLookupSwitchInsn(Label dflt, int[] keys, Label[] labels) {
        next();
        super.visitLookupSwitchInsn(dflt, keys, labels);
    }

    @Override
    public void visitMultiANewArrayInsn(String desc, int dims) {
        next();
        super.visitMultiANewArrayInsn(desc, dims);
    }
}

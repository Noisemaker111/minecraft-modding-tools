import java.util.*;
import org.objectweb.asm.*;

/** A mixin handler whose target's parameters changed, split in two: the handler Mixin sees, calling the old body as NAME$mmt. */
final class Split extends MethodVisitor {
    final JarPort port;

    final MethodVisitor handler, narrowed;
    final String owner, name, desc;
    final int access;
    final MixinRetargets.Adapter adapter;
    final boolean itf;

    Split(JarPort port, MethodVisitor handler, MethodVisitor body, MethodVisitor narrowed, String owner, String name, String desc, int access, MixinRetargets.Adapter adapter, boolean itf) {
        super(Opcodes.ASM9, body);
        this.port = port;
        this.itf = itf;
        this.handler = handler;
        this.narrowed = narrowed;
        this.owner = owner;
        this.name = name;
        this.desc = desc;
        this.access = access;
        this.adapter = adapter;
    }

    @Override
    public AnnotationVisitor visitAnnotation(String d, boolean visible) {
        return handler.visitAnnotation(d, visible);
    }

    @Override
    public void visitAnnotableParameterCount(int parameterCount, boolean visible) {
    }

    @Override
    public void visitParameter(String n, int access) {
        if (adapter.selfFrom() < 0) {
            super.visitParameter(n, access); // a body handed its object takes one parameter more than these name
        }
    }

    @Override
    public void visitLocalVariable(String n, String d, String signature, Label start, Label end, int index) {
        boolean handed = adapter.selfFrom() >= 0 && index == 0;
        super.visitLocalVariable(handed ? "self" : n, handed ? adapter.selfType() : d, handed ? null : signature, start, end, index);
    }

    @Override
    public AnnotationVisitor visitParameterAnnotation(int parameter, String d, boolean visible) {
        // What the handler takes after the arguments it re-declares (the CallbackInfo, sugar such as @Local) keeps its
        // annotations on the handler, where Mixin reads them; the body behind it is a plain method.
        int rest = Type.getArgumentTypes(desc).length - adapter.captured();
        int now = Type.getArgumentTypes(port.oldDesc(adapter.desc())).length;
        return parameter >= adapter.captured() ? handler.visitParameterAnnotation(now - rest + parameter - adapter.captured(), d, visible) : null;
    }

    @Override
    public void visitEnd() {
        super.visitEnd();
        boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;
        Type[] now = Type.getArgumentTypes(port.oldDesc(adapter.desc()));
        Type[] was = Type.getArgumentTypes(desc);
        int[] slots = new int[now.length];
        int next = isStatic ? 0 : 1;
        for (int i = 0; i < now.length; i++) {
            slots[i] = next;
            next += now[i].getSize();
        }
        handler.visitCode();
        int stack = isStatic ? 0 : 1;
        boolean self = adapter.selfFrom() >= 0;
        if (self) {
            // The body takes the object its code used as its own (StoodInMixins): made from a new parameter.
            handler.visitVarInsn(Opcodes.ALOAD, slots[adapter.selfFrom()]);
            port.conversions.steps(handler, adapter.selfVia());
        } else if (!isStatic) {
            handler.visitVarInsn(Opcodes.ALOAD, 0);
        }
        for (int j = 0; j < adapter.captured(); j++) {
            int f = adapter.from()[j];
            if (f == MixinRetargets.THIS) {
                handler.visitVarInsn(Opcodes.ALOAD, 0);
                port.conversions.steps(handler, adapter.via()[j]);
            } else if (f < 0) {
                Conversions.pushDefault(handler, was[j]);
            } else {
                handler.visitVarInsn(now[f].getOpcode(Opcodes.ILOAD), slots[f]);
                port.conversions.steps(handler, adapter.via()[j]);
            }
            stack += was[j].getSize();
        }
        // The CallbackInfo and what the handler takes after it (sugar, captured locals) pass through as they are.
        int fresh = adapter.fresh(), made = next;
        for (int j = now.length - (was.length - adapter.captured()); j < now.length; j++) {
            if (j == fresh) {
                // The body's CallbackInfoReturnable, made with the CallbackInfo's name and whether it may cancel.
                handler.visitTypeInsn(Opcodes.NEW, MixinRetargets.RETURNABLE);
                handler.visitInsn(Opcodes.DUP);
                handler.visitVarInsn(Opcodes.ALOAD, slots[j]);
                handler.visitMethodInsn(Opcodes.INVOKEVIRTUAL, MixinRetargets.INFO, "getId", "()Ljava/lang/String;", false);
                handler.visitVarInsn(Opcodes.ALOAD, slots[j]);
                handler.visitMethodInsn(Opcodes.INVOKEVIRTUAL, MixinRetargets.INFO, "isCancellable", "()Z", false);
                handler.visitMethodInsn(Opcodes.INVOKESPECIAL, MixinRetargets.RETURNABLE, "<init>", "(Ljava/lang/String;Z)V", false);
                handler.visitInsn(Opcodes.DUP);
                handler.visitVarInsn(Opcodes.ASTORE, made);
                stack += 4;
            } else {
                handler.visitVarInsn(now[j].getOpcode(Opcodes.ILOAD), slots[j]);
                if (narrowed != null && j == now.length - (was.length - adapter.captured())) {
                    narrow(now[j]);
                }
            }
            stack += now[j].getSize();
        }
        handler.visitMethodInsn(isStatic || self ? Opcodes.INVOKESTATIC : Opcodes.INVOKESPECIAL, owner, name + "$mmt", self ? bodyDesc(adapter, desc) : desc, itf);
        if (fresh >= 0) {
            // A cancel of the body's (setReturnValue cancels too) is the handler's own; the value has nowhere to go.
            Label done = new Label();
            handler.visitVarInsn(Opcodes.ALOAD, made);
            handler.visitMethodInsn(Opcodes.INVOKEVIRTUAL, MixinRetargets.INFO, "isCancelled", "()Z", false);
            handler.visitJumpInsn(Opcodes.IFEQ, done);
            handler.visitVarInsn(Opcodes.ALOAD, slots[fresh]);
            handler.visitMethodInsn(Opcodes.INVOKEVIRTUAL, MixinRetargets.INFO, "cancel", "()V", false);
            handler.visitLabel(done);
            List<Object> locals = new ArrayList<>();
            if (!isStatic) {
                locals.add(owner);
            }
            for (Type t : now) {
                locals.add(Conversions.frameType(t));
            }
            locals.add(MixinRetargets.RETURNABLE);
            handler.visitFrame(Opcodes.F_FULL, locals.size(), locals.toArray(), 0, new Object[0]);
        }
        handler.visitInsn(Type.getReturnType(desc).getOpcode(Opcodes.IRETURN));
        handler.visitMaxs(stack + Conversions.room(adapter.via()) + (self ? Conversions.room(new String[][] { adapter.selfVia() }) : 0), next + (fresh >= 0 ? 1 : 0));
        handler.visitEnd();
    }

    static final int NARROWED = Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC;
    static final String NARROWED_DESC = "(L" + MixinRetargets.OPERATION + ";[Ljava/lang/Object;)Ljava/lang/Object;";

    /** Its name: one for each handler, as two of one name may both be re-declared. */
    static String narrowedName(String name, String desc) {
        return name + "$mmt$call" + Integer.toHexString(desc.hashCode());
    }

    /**
     * The handler's Operation, on the stack, made into one the old body can call as it did: with the old call's values,
     * of which only those the new call takes are passed on.
     */
    void narrow(Type operation) {
        Type values = Type.getType("([Ljava/lang/Object;)Ljava/lang/Object;");
        handler.visitInvokeDynamicInsn("call", Type.getMethodDescriptor(operation, operation),
            new Handle(Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory",
                "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;", false),
            values, new Handle(Opcodes.H_INVOKESTATIC, owner, narrowedName(name, desc), NARROWED_DESC, itf), values);
        int[] from = adapter.operation();
        narrowed.visitCode();
        narrowed.visitVarInsn(Opcodes.ALOAD, 0);
        narrowed.visitLdcInsn(from.length);
        narrowed.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
        for (int j = 0; j < from.length; j++) {
            narrowed.visitInsn(Opcodes.DUP);
            narrowed.visitLdcInsn(j);
            narrowed.visitVarInsn(Opcodes.ALOAD, 1);
            narrowed.visitLdcInsn(from[j]);
            narrowed.visitInsn(Opcodes.AALOAD);
            narrowed.visitInsn(Opcodes.AASTORE);
        }
        narrowed.visitMethodInsn(Opcodes.INVOKEINTERFACE, MixinRetargets.OPERATION, "call", "([Ljava/lang/Object;)Ljava/lang/Object;", true);
        narrowed.visitInsn(Opcodes.ARETURN);
        narrowed.visitMaxs(7, 2);
        narrowed.visitEnd();
    }

    /** The descriptor of a body that takes the object it used as its own first, as a static method. */
    static String bodyDesc(MixinRetargets.Adapter adapter, String desc) {
        return "(" + adapter.selfType() + desc.substring(1);
    }
}

import java.util.*;
import org.objectweb.asm.*;

/** A call to a method the game or the loader moved: to the call the game's own code switched to, or to where the method went. */
final class MovedCalls {

    final Sites sites;

    MovedCalls(Sites sites) {
        this.sites = sites;
    }

    /**
     * A call the game's own code switched to another (Registry.getHolder -> HolderGetter.get): taken when the receiver
     * is one, the arguments and the result still fit, and the mod may call it.
     */
    boolean rewritten(String key, String owner, String desc, int opcode) {
        boolean isStatic = opcode == Opcodes.INVOKESTATIC;
        for (JarPort.Call c : sites.port.rewrites.getOrDefault(key, List.of())) {
            if (c.isStatic() != isStatic || !sites.port.links.widens(sites.port.desc(desc), c.desc()) || !sites.port.links.linksNew(sites.mod, sites.callers, c.owner(), 'm', c.name(), c.desc())) {
                continue;
            }
            if (!isStatic && !sites.isA(sites.port.cls(owner), c.owner())) {
                continue;
            }
            sites.invoke(isStatic, c);
            sites.mod.change("call rewritten from the game's code");
            return true;
        }
        return false;
    }

    /**
     * A call to a method the new release dropped, written to where the game's or loader's own files say it went, when
     * nothing in them called it to line up: the old method's whole body forwarded to one method the new release still
     * has (a deprecated alias), or, for a static method, exactly one class of the same project gained a public static
     * method of its name and signature (NeoForge 1.21.7 moved PacketDistributor.sendToServer to ClientPacketDistributor).
     * Arguments and result are the same, so the call is only retargeted. False when neither says where.
     */
    boolean relocated(String declOwner, String name, String desc) {
        GameDiff.Cls oldOwner = sites.port.a.classes.get(declOwner);
        GameDiff.Meth old = oldOwner == null ? null : oldOwner.methods.get(name + desc);
        if (old == null || old.special()) {
            return false;
        }
        if (!old.isStatic() && pulledUp(declOwner, name, desc)) {
            return true;
        }
        String newDesc = sites.port.desc(desc);
        String[] to = forwardedTo(old, newDesc);
        if (to == null && old.isStatic()) {
            to = movedStatic(declOwner, name, newDesc);
        }
        if (to == null || !sites.port.links.linksNew(sites.mod, sites.callers, to[0], 'm', to[1], newDesc)) {
            return false;
        }
        GameDiff.Cls holder = sites.port.b.classes.get(to[0]);
        boolean itf = holder != null && (holder.flags & Opcodes.ACC_INTERFACE) != 0;
        int op = old.isStatic() ? Opcodes.INVOKESTATIC : itf ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL;
        sites.emitMethodInsn(op, sites.port.inverse.getOrDefault(to[0], to[0]), to[1], sites.port.oldDesc(newDesc), itf);
        return true;
    }

    /**
     * A method moved into a class the new release split out above its owner, whose result is now typed by that class too
     * (26.4's withTooltip on a CycleButton builder gives back an AbstractCycleButton builder). The call is made with the
     * new signature on the same owner and its result cast to what the mod's code holds it as.
     */
    boolean pulledUp(String declOwner, String name, String desc) {
        String owner = sites.port.cls(declOwner), newDesc = sites.port.desc(desc);
        Type wanted = Type.getReturnType(newDesc);
        String args = newDesc.substring(0, newDesc.indexOf(')') + 1);
        if (Exposure.declaring(sites.port.b, owner, 'm', name, newDesc) != null) {
            return false;
        }
        for (GameDiff.Cls c = sites.port.b.classes.get(owner); c != null && c.sup != null; c = sites.port.b.classes.get(c.sup)) {
            if (!sites.port.links.splitOut(Type.getObjectType(owner), Type.getObjectType(c.sup))) {
                continue;
            }
            GameDiff.Cls up = sites.port.b.classes.get(c.sup);
            for (Map.Entry<String, GameDiff.Meth> e : up.methods.entrySet()) {
                if (!e.getKey().startsWith(name + args) || e.getValue().isStatic()) {
                    continue;
                }
                String found = e.getKey().substring(name.length());
                if (!sites.port.links.splitOut(wanted, Type.getReturnType(found)) || !sites.port.links.linksNew(sites.mod, sites.callers, owner, 'm', name, found)) {
                    continue;
                }
                sites.emitMethodInsn(Opcodes.INVOKEVIRTUAL, sites.port.inverse.getOrDefault(owner, owner), name, sites.port.oldDesc(found), false);
                if (!wanted.equals(Type.getReturnType(found))) {
                    String cast = wanted.getInternalName();
                    sites.emitTypeInsn(Opcodes.CHECKCAST, sites.port.inverse.getOrDefault(cast, cast));
                }
                return true;
            }
        }
        return false;
    }

    /**
     * {owner, name} (new names) of the one method old's body called and nothing else, when it takes and gives the same and
     * the new release has it, and the body passes its own parameters on unchanged and in order and returns what it gets.
     */
    String[] forwardedTo(GameDiff.Meth old, String newDesc) {
        GameDiff.Ref[] made = old.references();
        if (made.length != 1 || made[0].kind() != 'm' || !passesOn(old)) {
            return null;
        }
        GameDiff.Ref r = made[0];
        if (r.owner().equals(old.owner.name) && r.name().equals(old.name) || !newDesc.equals(sites.port.desc(r.desc()))) {
            return null;
        }
        GameDiff.Cls target = Exposure.declaring(sites.port.b, sites.port.cls(r.owner()), 'm', r.name(), newDesc);
        GameDiff.Meth m = target == null ? null : target.methods.get(r.name() + newDesc);
        if (m == null || m.isStatic() != old.isStatic()) {
            return null;
        }
        // An instance alias forwards on its own receiver: the new method must be callable on the old owner's instances.
        if (!old.isStatic() && !Exposure.assignable(sites.port.b, Exposure.dotted(sites.port.cls(old.owner.name)), Exposure.dotted(target.name))) {
            return null;
        }
        return new String[] { target.name, r.name() };
    }

    /**
     * Whether old's body is a call on its own arguments alone: its object (an instance method) and each parameter loaded
     * once, in order, from its own slot (a long or a double takes two), then the one call, then its result returned. A
     * body with one call and nothing else to name can still work its arguments out (-i, a + b, b before a) or change
     * the result (-call(i)); calling the method it called with the mod's arguments would then do something else. Read
     * from the opcodes the release read keeps, and the slots from the class file when the release has it.
     */
    static boolean passesOn(GameDiff.Meth old) {
        Type[] params = Type.getArgumentTypes(old.desc);
        StringBuilder loads = new StringBuilder();
        List<Integer> slots = new ArrayList<>();
        int slot = 0;
        if (!old.isStatic()) {
            loads.append(GameDiff.op(300 + java.lang.classfile.TypeKind.REFERENCE.ordinal()));
            slots.add(slot++);
        }
        for (Type p : params) {
            loads.append(GameDiff.op(300 + kind(p).ordinal()));
            slots.add(slot);
            slot += p.getSize();
        }
        String ops = old.ops;
        String returned = String.valueOf(GameDiff.op(returnOp(Type.getReturnType(old.desc)).ordinal()));
        if (ops == null || ops.length() != loads.length() + 2 || !ops.startsWith(loads.toString()) || !ops.endsWith(returned)) {
            return false;
        }
        char call = ops.charAt(loads.length());
        boolean invoke = false;
        for (java.lang.classfile.Opcode o : List.of(java.lang.classfile.Opcode.INVOKEVIRTUAL, java.lang.classfile.Opcode.INVOKESTATIC,
                java.lang.classfile.Opcode.INVOKEINTERFACE, java.lang.classfile.Opcode.INVOKESPECIAL)) {
            invoke |= call == GameDiff.op(o.ordinal());
        }
        return invoke && loadsFrom(old, slots);
    }

    /** The kind of value a load of p reads: an int for the types narrower than one. */
    static java.lang.classfile.TypeKind kind(Type p) {
        return switch (p.getSort()) {
            case Type.BOOLEAN, Type.BYTE, Type.CHAR, Type.SHORT, Type.INT -> java.lang.classfile.TypeKind.INT;
            case Type.LONG -> java.lang.classfile.TypeKind.LONG;
            case Type.FLOAT -> java.lang.classfile.TypeKind.FLOAT;
            case Type.DOUBLE -> java.lang.classfile.TypeKind.DOUBLE;
            default -> java.lang.classfile.TypeKind.REFERENCE;
        };
    }

    static java.lang.classfile.Opcode returnOp(Type r) {
        return switch (r.getSort()) {
            case Type.VOID -> java.lang.classfile.Opcode.RETURN;
            case Type.BOOLEAN, Type.BYTE, Type.CHAR, Type.SHORT, Type.INT -> java.lang.classfile.Opcode.IRETURN;
            case Type.LONG -> java.lang.classfile.Opcode.LRETURN;
            case Type.FLOAT -> java.lang.classfile.Opcode.FRETURN;
            case Type.DOUBLE -> java.lang.classfile.Opcode.DRETURN;
            default -> java.lang.classfile.Opcode.ARETURN;
        };
    }

    /**
     * Whether old's loads read the slots given, in order, as its class file says; true where the release keeps no file
     * for its class (a class made in a test), where the opcodes alone decided.
     */
    static boolean loadsFrom(GameDiff.Meth old, List<Integer> slots) {
        GameDiff.Origin o = old.owner.origin;
        if (o == null || o.bytes() == null) {
            return true;
        }
        java.lang.classfile.ClassModel cm = java.lang.classfile.ClassFile.of().parse(o.bytes());
        String raw = cm.thisClass().asInternalName();
        for (java.lang.classfile.MethodModel mm : cm.methods()) {
            String n = mm.methodName().stringValue(), d = mm.methodType().stringValue();
            if (!(o.names().method(raw, n, d) + o.names().desc(d)).equals(old.name + old.desc) || mm.code().isEmpty()) {
                continue;
            }
            List<Integer> read = new ArrayList<>();
            for (java.lang.classfile.CodeElement e : mm.code().get()) {
                if (e instanceof java.lang.classfile.instruction.LoadInstruction li) {
                    read.add(li.slot());
                }
            }
            return read.equals(slots);
        }
        return false;
    }

    /** {owner, name} of the one class in the same project (its first two package names) that gained a public static name+newDesc. */
    String[] movedStatic(String declOwner, String name, String newDesc) {
        return sites.port.overrides.movedStatics.computeIfAbsent(declOwner + "." + name + newDesc, key -> {
            String[] parts = sites.port.cls(declOwner).split("/");
            String project = parts.length > 2 ? parts[0] + "/" + parts[1] + "/" : "";
            String found = null;
            for (GameDiff.Cls c : sites.port.links.declaringIn(sites.port.b, name + newDesc, project)) {
                GameDiff.Meth m = c.methods.get(name + newDesc);
                if (!m.isStatic() || (m.flags & Opcodes.ACC_PUBLIC) == 0 || !c.name.startsWith(project)) {
                    continue;
                }
                GameDiff.Cls before = sites.port.a.classes.get(sites.port.inverse.getOrDefault(c.name, c.name));
                if (before != null && before.methods.containsKey(name + sites.port.oldDesc(newDesc))) {
                    continue;
                }
                if (found != null) {
                    return Optional.empty();
                }
                found = c.name;
            }
            return found == null ? Optional.<String[]>empty() : Optional.of(new String[] { found, name });
        }).orElse(null);
    }
}

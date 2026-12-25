import java.util.*;
import org.objectweb.asm.*;

/** A read of a field the update removed, answered by what the game still holds under it. */
final class RemovedFields {

    static final String REFERENCE = "net/minecraft/core/Holder$Reference";
    static final String REGISTRIES = "net/minecraft/core/registries/BuiltInRegistries";
    static final String BY_ID = "(Lnet/minecraft/resources/Identifier;)Ljava/lang/Object;";

    final Sites sites;

    RemovedFields(Sites sites) {
        this.sites = sites;
    }

    /**
     * A removed constant of the game whose value the old release registered under an id the new release still registers
     * (26.4 dropped hundreds of SoundEvents constants and kept every sound): the value is read from its registry by id.
     * The registry is the one named for the constant's type that holds the id. A constant that was the registry's own
     * reference and is now declared as any Holder (UI_BUTTON_CLICK) is read the same way, from the registry named for
     * the class that listed it (SoundEvents: sound_event).
     */
    boolean registered(String declOwner, String name, String desc) {
        GameDiff.Cls old = Exposure.declaring(sites.port.a, declOwner, 'f', name, null);
        GameDiff.Fld f = old == null ? null : old.fields.get(name);
        if (f == null || !f.desc.equals(desc) || (f.flags & Opcodes.ACC_STATIC) == 0 || !desc.startsWith("L")) {
            return false;
        }
        if (f.regId == null) {
            return false;
        }
        String type = sites.port.desc(desc);
        type = type.substring(1, type.length() - 1);
        boolean reference = type.equals(REFERENCE);
        String listed = reference ? f.owner.name.replaceFirst("s$", "") : type;
        String registry = listed.substring(listed.lastIndexOf('/') + 1).replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
        Map<String, Set<String>> ids = DataIds.report(sites.port.b.version);
        String path = f.regId, id = path.indexOf(':') < 0 ? "minecraft:" + path : path;
        if (ids == null || !ids.getOrDefault("minecraft:" + registry, Set.of()).contains(id)) {
            return false;
        }
        GameDiff.Cls registries = sites.port.b.classes.get(REGISTRIES);
        GameDiff.Fld held = registries == null ? null : registries.fields.get(registry.toUpperCase(Locale.ROOT));
        String get = reference ? "get" : "getValue", answers = reference ? BY_ID.replace("java/lang/Object", "java/util/Optional") : BY_ID;
        if (held == null || !sites.port.links.linksNew(sites.mod, sites.callers, "net/minecraft/core/Registry", 'm', get, answers)) {
            return false;
        }
        sites.emitFieldInsn(Opcodes.GETSTATIC, REGISTRIES, held.name, held.desc);
        sites.emitLdcInsn(path);
        sites.emitMethodInsn(Opcodes.INVOKESTATIC, "net/minecraft/resources/Identifier", "withDefaultNamespace", "(Ljava/lang/String;)Lnet/minecraft/resources/Identifier;", false);
        sites.emitMethodInsn(Opcodes.INVOKEINTERFACE, "net/minecraft/core/Registry", get, answers, true);
        if (reference) {
            sites.emitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/util/Optional", "orElseThrow", "()Ljava/lang/Object;", false);
        }
        sites.emitTypeInsn(Opcodes.CHECKCAST, sites.port.inverse.getOrDefault(type, type));
        sites.mod.change("removed constant read from its registry by id");
        return true;
    }

    /** A removed field its class now answers with a method of the same name and type (26.4's AbstractTexture.textureView()). */
    boolean getter(String owner, String declOwner, String name, String desc) {
        GameDiff.Cls old = Exposure.declaring(sites.port.a, declOwner, 'f', name, null);
        GameDiff.Fld f = old == null ? null : old.fields.get(name);
        String now = sites.port.cls(declOwner), getter = "()" + sites.port.desc(desc);
        if (f == null || !f.desc.equals(desc) || (f.flags & Opcodes.ACC_STATIC) != 0 || Exposure.declaring(sites.port.b, now, 'f', name, null) != null) {
            return false;
        }
        GameDiff.Cls holder = Exposure.declaring(sites.port.b, now, 'm', name, getter);
        if (holder == null || holder.methods.get(name + getter).isStatic() || !sites.port.links.linksNew(sites.mod, sites.callers, now, 'm', name, getter)) {
            return false;
        }
        boolean itf = (sites.port.b.classes.get(now).flags & Opcodes.ACC_INTERFACE) != 0;
        sites.emitMethodInsn(itf ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL, sites.port.inverse.getOrDefault(now, now), name, sites.port.oldDesc(getter), itf);
        sites.mod.change("removed field read through the method of its name");
        return true;
    }
}

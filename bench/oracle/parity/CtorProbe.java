import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;

interface CtorIface {}

abstract class CtorAbstract {
    public CtorAbstract() {}
}

enum CtorEnum { A }

class CtorLog {
    static int CLINIT = 0;
    static int CALLS = 0;
}

class CtorSample {
    static { CtorLog.CLINIT = 42; }

    final String label;
    final long value;

    public CtorSample() {
        CtorLog.CALLS++;
        this.label = "empty";
        this.value = 0;
    }

    public CtorSample(String label) {
        CtorLog.CALLS++;
        this.label = label;
        this.value = 1;
    }

    public CtorSample(String label, long value) {
        CtorLog.CALLS++;
        this.label = label;
        this.value = value;
    }

    private CtorSample(int secret) {
        CtorLog.CALLS++;
        this.label = "secret";
        this.value = secret;
    }

    public CtorSample(boolean explode) {
        CtorLog.CALLS++;
        throw new IllegalStateException("boom:" + explode);
    }
}

public class CtorProbe {
    static int probe() throws Exception {
        Constructor<?>[] pub = CtorSample.class.getConstructors();
        Constructor<?>[] decl = CtorSample.class.getDeclaredConstructors();
        if (pub.length != 4 || decl.length != 5) return -1;
        if (CtorLog.CLINIT != 0) return -2;

        // Fresh array and fresh mirrors on every call.
        Constructor<?> first = pub[0];
        pub[0] = null;
        Constructor<?>[] pub2 = CtorSample.class.getConstructors();
        if (pub2.length != 4 || pub2[0] == null || pub2[0] == first || !pub2[0].equals(first)) return -3;
        if (pub2[0].hashCode() != first.hashCode()) return -4;

        // Public parameterized lookup + mirror metadata + widening invocation.
        Constructor<CtorSample> c2 = CtorSample.class.getConstructor(String.class, long.class);
        if (c2.getDeclaringClass() != CtorSample.class) return -5;
        if (!c2.getName().equals("CtorSample")) return -6;
        if (!Modifier.isPublic(c2.getModifiers())) return -7;
        Class<?>[] pts = c2.getParameterTypes();
        if (pts.length != 2 || pts[0] != String.class || pts[1] != long.class) return -8;
        if (c2.getParameterCount() != 2) return -9;
        if (!c2.canAccess(null)) return -10;
        try { c2.canAccess("bad"); return -11; } catch (IllegalArgumentException expected) {}

        // Unsupported / constructor-less types.
        if (int.class.getConstructors().length != 0) return -12;
        if (String[].class.getDeclaredConstructors().length != 0) return -13;
        if (CtorIface.class.getConstructors().length != 0) return -14;
        try { int.class.getDeclaredConstructor(); return -15; } catch (NoSuchMethodException expected) {}
        try { CtorIface.class.getDeclaredConstructor(); return -16; } catch (NoSuchMethodException expected) {}

        // Missing overloads (supertype-only, widening-only, private via getConstructor).
        try { CtorSample.class.getConstructor(Object.class); return -17; } catch (NoSuchMethodException expected) {}
        try { CtorSample.class.getConstructor(int.class); return -18; } catch (NoSuchMethodException expected) {}

        // Private constructor access control + copy isolation.
        Constructor<CtorSample> p1 = CtorSample.class.getDeclaredConstructor(int.class);
        Constructor<CtorSample> p2 = CtorSample.class.getDeclaredConstructor(int.class);
        if (!Modifier.isPrivate(p1.getModifiers()) || p1.isSynthetic() || p1.isVarArgs()) return -19;
        try { p1.newInstance(7); return -20; } catch (IllegalAccessException expected) {}
        if (CtorLog.CLINIT != 0 || CtorLog.CALLS != 0) return -21;
        ((AccessibleObject) p1).setAccessible(true);
        CtorSample sPriv = p1.newInstance(7);
        if (!"secret".equals(sPriv.label) || sPriv.value != 7) return -22;
        if (CtorLog.CLINIT != 42 || CtorLog.CALLS != 1) return -23;
        try { p2.newInstance(8); return -24; } catch (IllegalAccessException expected) {}

        // Public parameterized invocation with int -> long widening.
        CtorSample sPub = c2.newInstance("hi", Integer.valueOf(19));
        if (!"hi".equals(sPub.label) || sPub.value != 19 || CtorLog.CALLS != 2) return -25;

        // Abstract class -> InstantiationException.
        Constructor<CtorAbstract> ca = CtorAbstract.class.getConstructor();
        try { ca.newInstance(); return -26; } catch (InstantiationException expected) {}

        // Enum class -> IllegalArgumentException even when accessible.
        Constructor<CtorEnum> ce = CtorEnum.class.getDeclaredConstructor(String.class, int.class);
        ce.setAccessible(true);
        try { ce.newInstance("X", 1); return -27; } catch (IllegalArgumentException expected) {}

        // Throwing constructor -> InvocationTargetException carrying cause, called once.
        Constructor<CtorSample> cb = CtorSample.class.getConstructor(boolean.class);
        try {
            cb.newInstance(Boolean.TRUE);
            return -28;
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof IllegalStateException)) return -29;
            if (e.getTargetException() != e.getCause()) return -30;
        }
        if (CtorLog.CALLS != 3) return -31;

        // Wrong argument type & null for primitive -> IllegalArgumentException, no extra call.
        try { cb.newInstance(new Object[] { null }); return -32; } catch (IllegalArgumentException expected) {}
        try { c2.newInstance(Integer.valueOf(1), Integer.valueOf(2)); return -33; } catch (IllegalArgumentException expected) {}
        if (CtorLog.CALLS != 3) return -34;

        return CtorLog.CLINIT * 10 + CtorLog.CALLS;
    }

    public static void main(String[] args) throws Exception {
        System.out.println(probe());
    }
}

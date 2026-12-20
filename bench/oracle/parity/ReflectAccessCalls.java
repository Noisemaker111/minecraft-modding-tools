import java.lang.reflect.InvocationTargetException;
import jdk.internal.reflect.ReflectionFactory;

public class ReflectAccessCalls {
    static int calls;
    final long value;

    public ReflectAccessCalls(long v) {
        calls++;
        if (v == -1) throw new IllegalStateException();
        value = v;
    }

    private ReflectAccessCalls() { calls++; value = -1; }

    static int probe() throws Exception {
        var factory = ReflectionFactory.getReflectionFactory();
        var ctor = ReflectAccessCalls.class.getConstructor(long.class);
        var instance = factory.newInstance(ctor, new Object[] {40}, ReflectAccessCalls.class);
        if (instance.value != 40 || calls != 1) return -1;
        try {
            factory.newInstance(ctor, new Object[] {"bad"}, ReflectAccessCalls.class);
            return -2;
        } catch (IllegalArgumentException expected) {}
        var hidden = ReflectAccessCalls.class.getDeclaredConstructor();
        hidden.setAccessible(true);
        try {
            factory.newInstance(hidden, new Object[0], CtorProbe.class);
            return -3;
        } catch (IllegalAccessException expected) {}
        if (calls != 1) return -4;
        try {
            factory.newInstance(ctor, new Object[] {-1}, ReflectAccessCalls.class);
            return -5;
        } catch (InvocationTargetException expected) {
            if (!(expected.getCause() instanceof IllegalStateException)) return -6;
        }
        return (int) instance.value + calls;
    }

    public static void main(String[] args) throws Exception {
        System.out.println(probe());
    }
}

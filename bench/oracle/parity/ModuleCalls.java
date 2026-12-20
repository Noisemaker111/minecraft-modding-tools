import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.lang.reflect.Modifier;
import java.util.Locale;

public class ModuleCalls {
    static class Lazy {
        static {
            rejectInitialization();
        }

        static void rejectInitialization() {
            throw new AssertionError("initialized");
        }
    }
    private enum Kind {
        NORMAL, SPECIAL {};
    }
    protected interface Contract {}
    static String lookup() {
        Module base = Object.class.getModule();
        Module app = ModuleCalls.class.getModule();
        if (!base.isNamed() || app.isNamed() || app.getClassLoader() != ModuleCalls.class.getClassLoader()
            || base.getClassLoader() != null || base != int[][].class.getModule()
            || app != ModuleCalls[][].class.getModule()
            || Class.forName(base, "java.lang.String") != String.class
            || Class.forName(base, "ModuleCalls") != null
            || Class.forName(app, "java.lang.String") != null
            || Class.forName(app, "ModuleCalls$Lazy") != Lazy.class) {
            return "bad module identity";
        }
        return base.getName();
    }

    static String root() {
        return format(Locale.ROOT);
    }

    static String english() {
        return format(Locale.US);
    }

    static String modifiers() {
        if (!Kind.class.isEnum() || Kind.SPECIAL.getClass().isEnum()
            || !Modifier.isStatic(Kind.class.getModifiers()) || !Modifier.isPrivate(Kind.class.getModifiers())
            || !Modifier.isPrivate(Kind[][].class.getModifiers()) || !Modifier.isFinal(Kind[][].class.getModifiers())
            || !Contract.class.isInterface() || Contract.class.getSuperclass() != null
            || !Modifier.isProtected(Contract.class.getModifiers()) || !Modifier.isAbstract(int.class.getModifiers())) {
            return "bad modifiers";
        }
        return "ok";
    }
    static String builder() {
        StringBuilder b = new StringBuilder("ab");
        b.setLength(4);
        if (b.length() != 4 || b.charAt(2) != '\0' || b.charAt(3) != '\0') {
            return "bad growth";
        }
        b.setLength(1);
        b.append('c');
        try {
            b.setLength(-1);
            return "missing exception";
        } catch (StringIndexOutOfBoundsException expected) {
            return b.toString();
        }
    }
    static String format(Locale locale) {
        return new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(locale)).format(1234.5);
    }
    public static void main(String[] args) {
        System.out.println(lookup());
        System.out.println(root());
        System.out.println(english());
        System.out.println(modifiers());
        System.out.println(builder());
    }
}

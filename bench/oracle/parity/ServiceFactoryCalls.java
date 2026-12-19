package org.apache.logging.log4j.util;

import java.lang.invoke.MethodHandles;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

// Package access lets the original library construct and bind its own call site.
public final class ServiceFactoryCalls {
    public interface Service { int read(); }
    static int writes;
    public static final class Provider implements Service {
        public Provider() { writes++; }
        public int read() { return 73; }
    }
    public static final class Broken implements Service {
        public Broken() { writes++; throw new IllegalStateException("marker"); }
        public int read() { throw new AssertionError(); }
    }

    public static int observe(boolean viaFactory) {
        var loader = ServiceFactoryCalls.class.getClassLoader();
        var service = viaFactory
            ? ServiceLoaderUtil.callServiceLoader(MethodHandles.lookup(), Service.class, loader, false)
            : ServiceLoader.load(Service.class, loader);
        if (!(service instanceof ServiceLoader<?>) || writes != 0) return -1;
        var it = service.iterator();
        if (!it.hasNext()) return writes == 0 ? 0 : -2;
        if (writes != 0) return -3;
        try {
            var value = it.next();
            if (writes != 1 || it.hasNext() || service.iterator().next() != value) return -4;
            return value.read();
        } catch (ServiceConfigurationError failure) {
            if (writes == 1 && failure.getCause() instanceof IllegalStateException e
                && "marker".equals(e.getMessage())) return 91;
            return -5;
        }
    }

    public static void main(String[] args) {
        System.out.println(observe(args.length != 0));
    }
}

package mmt.standin.net.neoforged.bus.api;

import java.lang.reflect.Method;
import java.util.function.Consumer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * NeoForge 20.4.253 dispatched both phases through one concrete client or level tick event. NeoForge
 * 20.5.21-beta split those events into concrete Pre and Post subclasses. The bus in both releases
 * rejects registrations for abstract classes. Register the original listener for both concrete types
 * so unregister still removes both and the bus applies the requested priority and cancellation filter.
 */
public final class IEventBus$TickSubscriptions {

    private IEventBus$TickSubscriptions() {}

    public static void addListener(IEventBus bus, Consumer listener) {
        addListener(bus, EventPriority.NORMAL, false, listener);
    }

    public static void addListener(IEventBus bus, EventPriority priority, Consumer listener) {
        addListener(bus, priority, false, listener);
    }

    public static void addListener(IEventBus bus, boolean receiveCanceled, Consumer listener) {
        addListener(bus, EventPriority.NORMAL, receiveCanceled, listener);
    }

    public static void addListener(IEventBus bus, EventPriority priority, boolean receiveCanceled, Consumer listener) {
        Class event = ListenerType.resolve(listener);
        if (!subscribe(bus, priority, receiveCanceled, event, listener)) {
            bus.addListener(priority, receiveCanceled, listener);
        }
    }

    public static void addListener(IEventBus bus, Class event, Consumer listener) {
        addListener(bus, EventPriority.NORMAL, false, event, listener);
    }

    public static void addListener(IEventBus bus, EventPriority priority, Class event, Consumer listener) {
        addListener(bus, priority, false, event, listener);
    }

    public static void addListener(IEventBus bus, boolean receiveCanceled, Class event, Consumer listener) {
        addListener(bus, EventPriority.NORMAL, receiveCanceled, event, listener);
    }

    public static void addListener(IEventBus bus, EventPriority priority, boolean receiveCanceled, Class event, Consumer listener) {
        if (!subscribe(bus, priority, receiveCanceled, event, listener)) {
            bus.addListener(priority, receiveCanceled, event, listener);
        }
    }

    private static boolean subscribe(IEventBus bus, EventPriority priority, boolean receiveCanceled, Class event, Consumer listener) {
        if (event == LevelTickEvent.class) {
            bus.addListener(priority, receiveCanceled, LevelTickEvent.Pre.class, listener);
            bus.addListener(priority, receiveCanceled, LevelTickEvent.Post.class, listener);
            return true;
        }
        // Resolve the client event classes only from a client listener's registration.
        if (event != null && event.getName().equals("net.neoforged.neoforge.client.event.ClientTickEvent")) {
            bus.addListener(priority, receiveCanceled, ClientTickEvent.Pre.class, listener);
            bus.addListener(priority, receiveCanceled, ClientTickEvent.Post.class, listener);
            return true;
        }
        return false;
    }

    private static final class ListenerType {

        private static final Method RESOLVE = resolver();

        private static Method resolver() {
            try {
                // EventBus.getEventClass uses TypeTools from the loader's module layer. It is outside the porter snapshot.
                Class<?> types = Class.forName("net.jodah.typetools.TypeResolver", true, IEventBus.class.getClassLoader());
                return types.getMethod("resolveRawArgument", Class.class, Class.class);
            } catch (ReflectiveOperationException absent) {
                throw new IllegalStateException("NeoForge's listener type resolver is unavailable", absent);
            }
        }

        private static Class resolve(Consumer listener) {
            try {
                return (Class) RESOLVE.invoke(null, Consumer.class, listener.getClass());
            } catch (ReflectiveOperationException failed) {
                throw new IllegalStateException("Could not resolve the event listener's type", failed);
            }
        }
    }
}

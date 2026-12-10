package mmt.standin.net.neoforged.neoforge.event;

import java.util.function.BooleanSupplier;
import net.minecraft.world.level.Level;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * NeoForge 20.4.253's EventHooks posted LevelTickEvent at START and END. The 20.5.21-beta hooks post
 * LevelTickEvent.Pre and LevelTickEvent.Post and the parent exposes getLevel and hasTime. Use the
 * native parent for subscriptions and select the corresponding subclass when constructing the event.
 */
public final class TickEvent$LevelTickEvent {

    private TickEvent$LevelTickEvent() {}

    public static LevelTickEvent init(LogicalSide side, TickEvent$Phase phase, Level level, BooleanSupplier haveTime) {
        LogicalSide levelSide = level.isClientSide ? LogicalSide.CLIENT : LogicalSide.SERVER;
        if (side != levelSide) {
            throw new IllegalArgumentException("The tick side must match the level's side");
        }
        return switch (phase) {
            case START -> new LevelTickEvent.Pre(haveTime, level);
            case END -> new LevelTickEvent.Post(haveTime, level);
        };
    }

    public static boolean isInstance(Object value) {
        return value instanceof LevelTickEvent;
    }

    public static Level level(LevelTickEvent event) {
        return event.getLevel();
    }

    public static boolean haveTime(LevelTickEvent event) {
        return event.hasTime();
    }
}

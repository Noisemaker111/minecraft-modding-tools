package mmt.standin.net.minecraft.client;

import net.minecraft.client.AmbientOcclusionStatus;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.ParticleStatus;

/**
 * 1.18.2's public settings fields backed by 1.19's Options accessors.
 *
 * In 1.18.2 the client read and wrote these values directly. In 1.19, Options holds each value in an OptionInstance;
 * its get() reads the setting and set() applies the setting's validation and update callback. The cloud setting is
 * exposed as cloudStatus(), and the three old float scales are stored as doubles.
 */
public final class Options {

    private Options() {}

    public static AmbientOcclusionStatus ambientOcclusion(net.minecraft.client.Options self) {
        return (AmbientOcclusionStatus) self.ambientOcclusion().get();
    }

    public static void ambientOcclusion(net.minecraft.client.Options self, AmbientOcclusionStatus value) {
        self.ambientOcclusion().set(value);
    }

    public static AttackIndicatorStatus attackIndicator(net.minecraft.client.Options self) {
        return (AttackIndicatorStatus) self.attackIndicator().get();
    }

    public static void attackIndicator(net.minecraft.client.Options self, AttackIndicatorStatus value) {
        self.attackIndicator().set(value);
    }

    public static int biomeBlendRadius(net.minecraft.client.Options self) {
        return (Integer) self.biomeBlendRadius().get();
    }

    public static void biomeBlendRadius(net.minecraft.client.Options self, int value) {
        self.biomeBlendRadius().set(value);
    }

    public static float entityDistanceScaling(net.minecraft.client.Options self) {
        return ((Double) self.entityDistanceScaling().get()).floatValue();
    }

    public static void entityDistanceScaling(net.minecraft.client.Options self, float value) {
        self.entityDistanceScaling().set((double) value);
    }

    public static boolean entityShadows(net.minecraft.client.Options self) {
        return (Boolean) self.entityShadows().get();
    }

    public static void entityShadows(net.minecraft.client.Options self, boolean value) {
        self.entityShadows().set(value);
    }

    public static float fovEffectScale(net.minecraft.client.Options self) {
        return ((Double) self.fovEffectScale().get()).floatValue();
    }

    public static void fovEffectScale(net.minecraft.client.Options self, float value) {
        self.fovEffectScale().set((double) value);
    }

    public static int framerateLimit(net.minecraft.client.Options self) {
        return (Integer) self.framerateLimit().get();
    }

    public static void framerateLimit(net.minecraft.client.Options self, int value) {
        self.framerateLimit().set(value);
    }

    public static boolean fullscreen(net.minecraft.client.Options self) {
        return (Boolean) self.fullscreen().get();
    }

    public static void fullscreen(net.minecraft.client.Options self, boolean value) {
        self.fullscreen().set(value);
    }

    public static double gamma(net.minecraft.client.Options self) {
        return (Double) self.gamma().get();
    }

    public static void gamma(net.minecraft.client.Options self, double value) {
        self.gamma().set(value);
    }

    public static GraphicsStatus graphicsMode(net.minecraft.client.Options self) {
        return (GraphicsStatus) self.graphicsMode().get();
    }

    public static void graphicsMode(net.minecraft.client.Options self, GraphicsStatus value) {
        self.graphicsMode().set(value);
    }

    public static int guiScale(net.minecraft.client.Options self) {
        return (Integer) self.guiScale().get();
    }

    public static void guiScale(net.minecraft.client.Options self, int value) {
        self.guiScale().set(value);
    }

    public static int mipmapLevels(net.minecraft.client.Options self) {
        return (Integer) self.mipmapLevels().get();
    }

    public static void mipmapLevels(net.minecraft.client.Options self, int value) {
        self.mipmapLevels().set(value);
    }

    public static ParticleStatus particles(net.minecraft.client.Options self) {
        return (ParticleStatus) self.particles().get();
    }

    public static void particles(net.minecraft.client.Options self, ParticleStatus value) {
        self.particles().set(value);
    }

    public static CloudStatus renderClouds(net.minecraft.client.Options self) {
        return (CloudStatus) self.cloudStatus().get();
    }

    public static void renderClouds(net.minecraft.client.Options self, CloudStatus value) {
        self.cloudStatus().set(value);
    }

    public static int renderDistance(net.minecraft.client.Options self) {
        return (Integer) self.renderDistance().get();
    }

    public static void renderDistance(net.minecraft.client.Options self, int value) {
        self.renderDistance().set(value);
    }

    public static float screenEffectScale(net.minecraft.client.Options self) {
        return ((Double) self.screenEffectScale().get()).floatValue();
    }

    public static void screenEffectScale(net.minecraft.client.Options self, float value) {
        self.screenEffectScale().set((double) value);
    }

    public static double sensitivity(net.minecraft.client.Options self) {
        return (Double) self.sensitivity().get();
    }

    public static void sensitivity(net.minecraft.client.Options self, double value) {
        self.sensitivity().set(value);
    }

    public static boolean showAutosaveIndicator(net.minecraft.client.Options self) {
        return (Boolean) self.showAutosaveIndicator().get();
    }

    public static void showAutosaveIndicator(net.minecraft.client.Options self, boolean value) {
        self.showAutosaveIndicator().set(value);
    }

    public static int simulationDistance(net.minecraft.client.Options self) {
        return (Integer) self.simulationDistance().get();
    }

    public static void simulationDistance(net.minecraft.client.Options self, int value) {
        self.simulationDistance().set(value);
    }

    public static boolean toggleCrouch(net.minecraft.client.Options self) {
        return (Boolean) self.toggleCrouch().get();
    }

    public static void toggleCrouch(net.minecraft.client.Options self, boolean value) {
        self.toggleCrouch().set(value);
    }
}

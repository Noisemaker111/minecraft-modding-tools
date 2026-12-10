package mmt.standin.com.mojang.blaze3d.shaders;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Locale;

/**
 * 1.21.1's BlendMode on 1.21.2.
 *
 * Read from both releases: 1.21.1's BlendMode stored GL blend equation and source/destination factors and applied them
 * through RenderSystem.enableBlend/disableBlend/blendEquation/blendFunc/blendFuncSeparate. 1.21.2 deleted BlendMode
 * during the shader pipeline rewrite, while keeping all five RenderSystem blend methods intact.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): BlendMode was removed along with ShaderInstance.
 */
public class BlendMode {

    private static BlendMode lastApplied;

    private final int srcColorFactor;
    private final int srcAlphaFactor;
    private final int dstColorFactor;
    private final int dstAlphaFactor;
    private final int blendFunc;
    private final boolean separateBlend;
    private final boolean opaque;

    private BlendMode(boolean separateBlend, boolean opaque, int srcColorFactor, int dstColorFactor, int srcAlphaFactor, int dstAlphaFactor, int blendFunc) {
        this.separateBlend = separateBlend;
        this.srcColorFactor = srcColorFactor;
        this.dstColorFactor = dstColorFactor;
        this.srcAlphaFactor = srcAlphaFactor;
        this.dstAlphaFactor = dstAlphaFactor;
        this.opaque = opaque;
        this.blendFunc = blendFunc;
    }

    public BlendMode() {
        this(false, true, 1, 0, 1, 0, 32774);
    }

    public BlendMode(int srcFactor, int dstFactor, int blendFunc) {
        this(false, false, srcFactor, dstFactor, srcFactor, dstFactor, blendFunc);
    }

    public BlendMode(int srcColorFactor, int dstColorFactor, int srcAlphaFactor, int dstAlphaFactor, int blendFunc) {
        this(true, false, srcColorFactor, dstColorFactor, srcAlphaFactor, dstAlphaFactor, blendFunc);
    }

    public void apply() {
        if (this.equals(lastApplied)) {
            return;
        }
        if (lastApplied == null || this.opaque != lastApplied.isOpaque()) {
            lastApplied = this;
            if (this.opaque) {
                RenderSystem.disableBlend();
                return;
            }
            RenderSystem.enableBlend();
        }
        RenderSystem.blendEquation(this.blendFunc);
        if (this.separateBlend) {
            RenderSystem.blendFuncSeparate(this.srcColorFactor, this.dstColorFactor, this.srcAlphaFactor, this.dstAlphaFactor);
        } else {
            RenderSystem.blendFunc(this.srcColorFactor, this.dstColorFactor);
        }
    }

    public boolean isOpaque() {
        return this.opaque;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof BlendMode mode)) {
            return false;
        }
        if (this.blendFunc != mode.blendFunc || this.dstAlphaFactor != mode.dstAlphaFactor || this.dstColorFactor != mode.dstColorFactor) {
            return false;
        }
        return this.opaque == mode.opaque && this.separateBlend == mode.separateBlend && this.srcAlphaFactor == mode.srcAlphaFactor && this.srcColorFactor == mode.srcColorFactor;
    }

    @Override
    public int hashCode() {
        int h = this.srcColorFactor;
        h = 31 * h + this.srcAlphaFactor;
        h = 31 * h + this.dstColorFactor;
        h = 31 * h + this.dstAlphaFactor;
        h = 31 * h + this.blendFunc;
        h = 31 * h + (this.separateBlend ? 1 : 0);
        h = 31 * h + (this.opaque ? 1 : 0);
        return h;
    }

    public static int stringToBlendFunc(String name) {
        String s = name.trim().toLowerCase(Locale.ROOT);
        if ("add".equals(s)) {
            return 32774;
        }
        if ("subtract".equals(s)) {
            return 32778;
        }
        if ("reversesubtract".equals(s) || "reverse_subtract".equals(s)) {
            return 32779;
        }
        if ("min".equals(s)) {
            return 32775;
        }
        if ("max".equals(s)) {
            return 32776;
        }
        return 32774;
    }

    public static int stringToBlendFactor(String name) {
        String s = name.trim().toLowerCase(Locale.ROOT).replace("_", "").replace("subtract", "minus").replace("one", "1").replace("zero", "0");
        if ("0".equals(s)) {
            return 0;
        }
        if ("1".equals(s)) {
            return 1;
        }
        if ("srccolor".equals(s)) {
            return 768;
        }
        if ("1minussrccolor".equals(s)) {
            return 769;
        }
        if ("dstcolor".equals(s)) {
            return 774;
        }
        if ("1minusdstcolor".equals(s)) {
            return 775;
        }
        if ("srcalpha".equals(s)) {
            return 770;
        }
        if ("1minussrcalpha".equals(s)) {
            return 771;
        }
        if ("dstalpha".equals(s)) {
            return 772;
        }
        if ("1minusdstalpha".equals(s)) {
            return 773;
        }
        return -1;
    }
}

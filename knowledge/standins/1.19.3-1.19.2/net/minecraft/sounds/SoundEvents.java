package mmt.standin.net.minecraft.sounds;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.19.3's SoundEvents fields that hold a Holder.Reference of a sound (UI_BUTTON_CLICK, the music discs, goat horns ...)
 * on 1.19.2's, which hold the SoundEvent itself.
 *
 * Read from both releases: 1.19.3 registers these sounds with registerForHolder, which keeps the registry's reference
 * holder; 1.19.2 registers the same sounds, under the same names and ids, with register, which keeps the sound. Each
 * here is 1.19.2's sound's reference holder in 1.19.2's sound registry, looked up by its id, the holder 1.19.2's own
 * registry hands out for it. Looked up by id, not read from 1.19.2's fields, so a port on to an older release that
 * lacks one of these sounds still links, and only playing that sound meets it.
 * The six NOTE_BLOCK_IMITATE_ sounds 1.19.3 added have no 1.19.2 sound and stay breaks.
 */
public final class SoundEvents {

    private SoundEvents() {}

    public static Holder.Reference AMBIENT_CAVE() {
        return holder("ambient.cave");
    }

    public static Holder.Reference AMBIENT_BASALT_DELTAS_ADDITIONS() {
        return holder("ambient.basalt_deltas.additions");
    }

    public static Holder.Reference AMBIENT_BASALT_DELTAS_LOOP() {
        return holder("ambient.basalt_deltas.loop");
    }

    public static Holder.Reference AMBIENT_BASALT_DELTAS_MOOD() {
        return holder("ambient.basalt_deltas.mood");
    }

    public static Holder.Reference AMBIENT_CRIMSON_FOREST_ADDITIONS() {
        return holder("ambient.crimson_forest.additions");
    }

    public static Holder.Reference AMBIENT_CRIMSON_FOREST_LOOP() {
        return holder("ambient.crimson_forest.loop");
    }

    public static Holder.Reference AMBIENT_CRIMSON_FOREST_MOOD() {
        return holder("ambient.crimson_forest.mood");
    }

    public static Holder.Reference AMBIENT_NETHER_WASTES_ADDITIONS() {
        return holder("ambient.nether_wastes.additions");
    }

    public static Holder.Reference AMBIENT_NETHER_WASTES_LOOP() {
        return holder("ambient.nether_wastes.loop");
    }

    public static Holder.Reference AMBIENT_NETHER_WASTES_MOOD() {
        return holder("ambient.nether_wastes.mood");
    }

    public static Holder.Reference AMBIENT_SOUL_SAND_VALLEY_ADDITIONS() {
        return holder("ambient.soul_sand_valley.additions");
    }

    public static Holder.Reference AMBIENT_SOUL_SAND_VALLEY_LOOP() {
        return holder("ambient.soul_sand_valley.loop");
    }

    public static Holder.Reference AMBIENT_SOUL_SAND_VALLEY_MOOD() {
        return holder("ambient.soul_sand_valley.mood");
    }

    public static Holder.Reference AMBIENT_WARPED_FOREST_ADDITIONS() {
        return holder("ambient.warped_forest.additions");
    }

    public static Holder.Reference AMBIENT_WARPED_FOREST_LOOP() {
        return holder("ambient.warped_forest.loop");
    }

    public static Holder.Reference AMBIENT_WARPED_FOREST_MOOD() {
        return holder("ambient.warped_forest.mood");
    }

    public static Holder.Reference MUSIC_CREATIVE() {
        return holder("music.creative");
    }

    public static Holder.Reference MUSIC_CREDITS() {
        return holder("music.credits");
    }

    public static Holder.Reference MUSIC_DRAGON() {
        return holder("music.dragon");
    }

    public static Holder.Reference MUSIC_END() {
        return holder("music.end");
    }

    public static Holder.Reference MUSIC_GAME() {
        return holder("music.game");
    }

    public static Holder.Reference MUSIC_MENU() {
        return holder("music.menu");
    }

    public static Holder.Reference MUSIC_BIOME_BASALT_DELTAS() {
        return holder("music.nether.basalt_deltas");
    }

    public static Holder.Reference MUSIC_BIOME_CRIMSON_FOREST() {
        return holder("music.nether.crimson_forest");
    }

    public static Holder.Reference MUSIC_BIOME_DEEP_DARK() {
        return holder("music.overworld.deep_dark");
    }

    public static Holder.Reference MUSIC_BIOME_DRIPSTONE_CAVES() {
        return holder("music.overworld.dripstone_caves");
    }

    public static Holder.Reference MUSIC_BIOME_GROVE() {
        return holder("music.overworld.grove");
    }

    public static Holder.Reference MUSIC_BIOME_JAGGED_PEAKS() {
        return holder("music.overworld.jagged_peaks");
    }

    public static Holder.Reference MUSIC_BIOME_LUSH_CAVES() {
        return holder("music.overworld.lush_caves");
    }

    public static Holder.Reference MUSIC_BIOME_SWAMP() {
        return holder("music.overworld.swamp");
    }

    public static Holder.Reference MUSIC_BIOME_JUNGLE_AND_FOREST() {
        return holder("music.overworld.jungle_and_forest");
    }

    public static Holder.Reference MUSIC_BIOME_OLD_GROWTH_TAIGA() {
        return holder("music.overworld.old_growth_taiga");
    }

    public static Holder.Reference MUSIC_BIOME_MEADOW() {
        return holder("music.overworld.meadow");
    }

    public static Holder.Reference MUSIC_BIOME_NETHER_WASTES() {
        return holder("music.nether.nether_wastes");
    }

    public static Holder.Reference MUSIC_BIOME_FROZEN_PEAKS() {
        return holder("music.overworld.frozen_peaks");
    }

    public static Holder.Reference MUSIC_BIOME_SNOWY_SLOPES() {
        return holder("music.overworld.snowy_slopes");
    }

    public static Holder.Reference MUSIC_BIOME_SOUL_SAND_VALLEY() {
        return holder("music.nether.soul_sand_valley");
    }

    public static Holder.Reference MUSIC_BIOME_STONY_PEAKS() {
        return holder("music.overworld.stony_peaks");
    }

    public static Holder.Reference MUSIC_BIOME_WARPED_FOREST() {
        return holder("music.nether.warped_forest");
    }

    public static Holder.Reference MUSIC_UNDER_WATER() {
        return holder("music.under_water");
    }

    public static Holder.Reference NOTE_BLOCK_BASEDRUM() {
        return holder("block.note_block.basedrum");
    }

    public static Holder.Reference NOTE_BLOCK_BASS() {
        return holder("block.note_block.bass");
    }

    public static Holder.Reference NOTE_BLOCK_BELL() {
        return holder("block.note_block.bell");
    }

    public static Holder.Reference NOTE_BLOCK_CHIME() {
        return holder("block.note_block.chime");
    }

    public static Holder.Reference NOTE_BLOCK_FLUTE() {
        return holder("block.note_block.flute");
    }

    public static Holder.Reference NOTE_BLOCK_GUITAR() {
        return holder("block.note_block.guitar");
    }

    public static Holder.Reference NOTE_BLOCK_HARP() {
        return holder("block.note_block.harp");
    }

    public static Holder.Reference NOTE_BLOCK_HAT() {
        return holder("block.note_block.hat");
    }

    public static Holder.Reference NOTE_BLOCK_PLING() {
        return holder("block.note_block.pling");
    }

    public static Holder.Reference NOTE_BLOCK_SNARE() {
        return holder("block.note_block.snare");
    }

    public static Holder.Reference NOTE_BLOCK_XYLOPHONE() {
        return holder("block.note_block.xylophone");
    }

    public static Holder.Reference NOTE_BLOCK_IRON_XYLOPHONE() {
        return holder("block.note_block.iron_xylophone");
    }

    public static Holder.Reference NOTE_BLOCK_COW_BELL() {
        return holder("block.note_block.cow_bell");
    }

    public static Holder.Reference NOTE_BLOCK_DIDGERIDOO() {
        return holder("block.note_block.didgeridoo");
    }

    public static Holder.Reference NOTE_BLOCK_BIT() {
        return holder("block.note_block.bit");
    }

    public static Holder.Reference NOTE_BLOCK_BANJO() {
        return holder("block.note_block.banjo");
    }

    public static Holder.Reference RAID_HORN() {
        return holder("event.raid.horn");
    }

    public static Holder.Reference RESPAWN_ANCHOR_DEPLETE() {
        return holder("block.respawn_anchor.deplete");
    }

    public static Holder.Reference UI_BUTTON_CLICK() {
        return holder("ui.button.click");
    }

    private static Holder.Reference holder(String name) {
        return (Holder.Reference) Registry.SOUND_EVENT.getHolderOrThrow(ResourceKey.create(Registry.SOUND_EVENT_REGISTRY, new ResourceLocation(name)));
    }
}

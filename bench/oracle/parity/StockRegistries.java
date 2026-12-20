import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import net.minecraft.tags.TagKey;
import net.minecraft.core.Registry;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.MapColor;

// Run after stock bootstrap. Access transformers can expose private fields to callers.
public final class StockRegistries {
    private static boolean matches(Field field, Class<?> type) {
        int flags = field.getModifiers();
        return Modifier.isStatic(flags) && Modifier.isFinal(flags) && type.isAssignableFrom(field.getType());
    }

    private static String row(Field field, ResourceLocation id) {
        return field.getName() + "\t" + field.getType().descriptorString() + "\t" + id;
    }

    // Discover tag holders in the named game archive. A Java field name
    // alone cannot tell us the registry or the slash-separated tag path.
    private static void writeTags() throws Exception {
        var source = TagKey.class.getProtectionDomain().getCodeSource().getLocation();
        var tags = new TreeSet<String>();
        try (var jar = new JarFile(Path.of(source.toURI()).toFile())) {
            for (var entry : jar.stream().toList()) {
                var name = entry.getName();
                if (!name.matches("net/minecraft/tags/[^/$]+Tags[.]class")) continue;
                var owner = name.substring(0, name.length() - 6);
                var type = Class.forName(owner.replace('/', '.'), false, TagKey.class.getClassLoader());
                for (var field : type.getDeclaredFields()) {
                    if (!matches(field, TagKey.class)) continue;
                    field.setAccessible(true);
                    var tag = (TagKey<?>)field.get(null);
                    if (tag == null || TagKey.create(tag.registry(), tag.location()) != tag)
                        throw new AssertionError("Missing or non-interned tag " + field);
                    var row = owner + "\t" + field.getName() + "\t" + tag.registry().location() + "\t" + tag.location();
                    if (!tags.add(row)) throw new AssertionError("Duplicate " + field);
                }
            }
        }
        if (tags.isEmpty()) throw new AssertionError("No stock tag keys");
        Files.writeString(Path.of("tag_fields_1_21_1.tsv"), String.join("\n", tags) + "\n");
    }

    private static <T extends Comparable<T>> String domain(Property<T> property) {
        var values = new java.util.ArrayList<String>();
        var seen = new HashSet<String>();
        for (T value : property.getPossibleValues()) {
            var text = property.getName(value);
            if (!text.matches("[a-z0-9_]+") || !seen.add(text)
                    || !property.getValue(text).orElseThrow().equals(value))
                throw new AssertionError("Non-reversible property " + property);
            var identity = value instanceof Enum<?> entry ? entry.name() : value.toString();
            if (!identity.matches("[A-Za-z0-9_]+")) throw new AssertionError(identity);
            values.add(text + "=" + identity);
        }
        if (values.size() < 2 || property.getValue("not-a-value!").isPresent())
            throw new AssertionError("Invalid domain " + property);
        return String.join(",", values);
    }

    private static void writeProperties() throws Exception {
        var rows = new TreeSet<String>();
        var aliases = new java.util.IdentityHashMap<Property<?>, String>();
        var members = BlockStateProperties.class.getDeclaredFields();
        java.util.Arrays.sort(members, java.util.Comparator.comparing(Field::getName));
        for (var field : members) {
            if (!matches(field, Property.class)) continue;
            field.setAccessible(true);
            var property = (Property<?>)field.get(null);
            if (property == null || property.getClass() != field.getType())
                throw new AssertionError("Unexpected property class " + field);
            var first = aliases.computeIfAbsent(property, ignored -> field.getName());
            rows.add(field.getName() + "\t" + field.getType().descriptorString() + "\t" + first
                    + "\t" + property.getName() + "\t" + property.getValueClass().descriptorString()
                    + "\t" + domain(property));
        }
        if (rows.isEmpty()) throw new AssertionError("No block state properties");
        Files.writeString(Path.of("property_fields_1_21_1.tsv"), String.join("\n", rows) + "\n");
        // Only link fields that refer to the very same stock object. Distinct
        // properties can share both a serialized name and a value domain.
        var visited = new HashSet<Class<?>>();
        var links = new TreeSet<String>();
        for (var block : BuiltInRegistries.BLOCK) {
            for (Class<?> owner = block.getClass(); owner != null && visited.add(owner);
                    owner = owner.getSuperclass()) {
                for (var field : owner.getDeclaredFields()) {
                    if (!matches(field, Property.class)) continue;
                    field.setAccessible(true);
                    var canonical = aliases.get(field.get(null));
                    if (canonical == null) continue;
                    links.add(owner.getName().replace('.', '/') + "\t" + field.getName()
                            + "\t" + field.getType().descriptorString() + "\t" + canonical);
                }
            }
        }
        if (links.isEmpty()) throw new AssertionError("No stock property aliases");
        Files.writeString(Path.of("property_aliases_1_21_1.tsv"), String.join("\n", links) + "\n");
    }

    private static String staticIdentity(Class<?> owner, Object value) throws Exception {
        for (var field : owner.getFields()) {
            if (matches(field, value.getClass()) && field.get(null) == value)
                return owner.getName().replace('.', '/') + " " + field.getName() + " " + field.getType().descriptorString();
        }
        throw new AssertionError("No static identity on " + owner + " for " + value);
    }

    @SuppressWarnings("unchecked")
    private static void writeBlockSettings() throws Exception {
        var source = BlockBehaviour.class.getDeclaredField("properties");
        source.setAccessible(true);
        var type = BlockBehaviour.Properties.class;
        var defaults = BlockBehaviour.Properties.of();
        var rows = new TreeSet<String>();
        // The pinned Blocks initializer supplies constant color and light for these providers.
        // The remaining predicates must be the original Properties constructor's callbacks.
        for (var block : new Block[]{Blocks.ENCHANTING_TABLE, Blocks.OBSIDIAN}) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (BuiltInRegistries.BLOCK.get(id) != block) throw new AssertionError(id);
            var properties = (BlockBehaviour.Properties)source.get(block);
            var copy = BlockBehaviour.Properties.ofFullCopy(block);
            if (copy == properties) throw new AssertionError("Aliased settings for " + id);
            for (var field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                var value = field.get(properties);
                if (field.getType().isPrimitive() ? !value.equals(field.get(copy)) : value != field.get(copy))
                    throw new AssertionError("Copy changed " + field + " for " + id);
                var name = field.getName();
                String encoded;
                if (value == null) {
                    encoded = "null";
                } else if (value instanceof Boolean flag) {
                    encoded = "bool " + flag;
                } else if (value instanceof Float number) {
                    encoded = "float " + number;
                } else if (name.equals("mapColor")) {
                    var fn = (java.util.function.Function<BlockState, MapColor>)value;
                    var color = fn.apply(null);
                    if (fn.apply(block.defaultBlockState()) != color || fn.apply(Blocks.AIR.defaultBlockState()) != color)
                        throw new AssertionError("State-dependent color for " + id);
                    encoded = "color " + staticIdentity(MapColor.class, color);
                } else if (name.equals("lightEmission")) {
                    var fn = (java.util.function.ToIntFunction<BlockState>)value;
                    int light = fn.applyAsInt(null);
                    if (fn.applyAsInt(block.defaultBlockState()) != light || fn.applyAsInt(Blocks.AIR.defaultBlockState()) != light)
                        throw new AssertionError("State-dependent light for " + id);
                    encoded = "light " + light;
                } else if (value instanceof BlockBehaviour.StatePredicate || value instanceof BlockBehaviour.StateArgumentPredicate<?>) {
                    if (value != field.get(defaults)) throw new AssertionError("Nondefault callback " + field + " for " + id);
                    encoded = "predicate";
                } else {
                    var owner = name.equals("requiredFeatures") ? net.minecraft.world.flag.FeatureFlags.class : field.getType();
                    encoded = "static " + staticIdentity(owner, value);
                }
                rows.add(id + "\t" + name + "\t" + encoded);
            }
        }
        Files.writeString(Path.of("block_settings_1_21_1.tsv"), String.join("\n", rows) + "\n");
    }

    private static void writeBlockHierarchy() throws Exception {
        var pending = new java.util.ArrayDeque<Class<?>>(java.util.List.of(
                Block.class, BlockState.class, net.minecraft.world.level.block.state.StateDefinition.class,
                net.minecraft.world.level.block.entity.BlockEntity.class,
                net.minecraft.world.item.BlockItem.class,
                net.minecraft.world.item.context.BlockPlaceContext.class, net.minecraft.core.Direction.class,
                net.minecraft.core.DefaultedRegistry.class, net.minecraft.core.MappedRegistry.class));
        var seen = new HashSet<Class<?>>();
        var rows = new TreeSet<String>();
        while (!pending.isEmpty()) {
            var type = pending.remove();
            if (!type.getName().startsWith("net.minecraft.") || !seen.add(type)) continue;
            var parents = new java.util.ArrayList<Class<?>>();
            if (type.getSuperclass() != null) parents.add(type.getSuperclass());
            parents.addAll(java.util.List.of(type.getInterfaces()));
            for (var parent : parents) pending.add(parent);
            var names = parents.stream().map(t -> t.getName().replace('.', '/')).toList();
            rows.add(type.getName().replace('.', '/') + (names.isEmpty() ? "" : "\t" + String.join("\t", names)));
        }
        Files.writeString(Path.of("block_hierarchy_1_21_1.tsv"), String.join("\n", rows) + "\n");
    }

    public static void write() throws Exception {
        var componentFields = new TreeSet<String>();
        var componentIds = new HashSet<ResourceLocation>();
        var components = BuiltInRegistries.DATA_COMPONENT_TYPE;
        for (var field : net.minecraft.core.component.DataComponents.class.getDeclaredFields()) {
            if (!matches(field, net.minecraft.core.component.DataComponentType.class)) continue;
            field.setAccessible(true);
            var type = (net.minecraft.core.component.DataComponentType<?>)field.get(null);
            var id = components.getKey(type);
            if (id == null || components.get(id) != type || !componentIds.add(id))
                throw new AssertionError("Unregistered or aliased component " + field);
            componentFields.add(row(field, id));
        }
        if (componentFields.isEmpty()) throw new AssertionError("Missing component types");
        Files.writeString(Path.of("component_fields_1_21_1.tsv"), String.join("\n",componentFields) + "\n");
        writeBlockSettings();
        writeBlockHierarchy();
        writeProperties();
        writeTags();
        var sounds = BuiltInRegistries.SOUND_EVENT;
        var soundFields = new java.util.IdentityHashMap<SoundEvent, String>();
        for (var field : SoundEvents.class.getDeclaredFields()) {
            if (!matches(field, SoundEvent.class) && !matches(field, Holder.class)) continue;
            field.setAccessible(true);
            var value = field.get(null);
            var sound = (SoundEvent) (value instanceof Holder<?> holder ? holder.value() : value);
            var id = sounds.getKey(sound);
            if (id == null || !id.equals(sound.getLocation()) || sounds.get(id) != sound
                    || soundFields.put(sound, row(field, id)) != null)
                throw new AssertionError("Unregistered or aliased sound " + field);
            if (value instanceof Holder<?> && sounds.getHolder(id).orElseThrow() != value)
                throw new AssertionError("Wrong sound holder " + field);
        }
        var soundRows = new java.util.ArrayList<String>();
        for (var sound : sounds) {
            var id = sounds.getKey(sound);
            if (!id.equals(sound.getLocation())) throw new AssertionError("Wrong sound location " + id);
            var row = soundFields.getOrDefault(sound, "-\t-\t" + id);
            float near = sound.getRange(1.0f);
            float far = sound.getRange(2.0f);
            if (near != far && (near != 16.0f || far != 32.0f))
                throw new AssertionError("Unknown range policy " + id);
            soundRows.add(row + "\t" + (near == far ? Float.toString(near) : "variable"));
        }
        if (soundFields.isEmpty()) throw new AssertionError("Missing sound fields");
        Files.writeString(Path.of("sound_fields_1_21_1.tsv"), String.join("\n", soundRows) + "\n");

        var blocks = BuiltInRegistries.BLOCK;
        var byBlock = new java.util.IdentityHashMap<Block, String>();
        for (var field : Blocks.class.getDeclaredFields()) {
            if (!matches(field, Block.class)) continue;
            field.setAccessible(true);
            var block = (Block) field.get(null);
            var id = blocks.getKey(block);
            if (id == null || blocks.get(id) != block || byBlock.containsKey(block))
                throw new AssertionError("Unregistered or aliased block " + field);
            byBlock.put(block, row(field, id) + "\t" + block.defaultBlockState().isAir());
        }
        var ordered = new java.util.ArrayList<String>();
        for (var block : blocks) ordered.add(byBlock.get(block));
        if (ordered.isEmpty() || ordered.contains(null) || ordered.size() != byBlock.size())
            throw new AssertionError("Block registry and fields disagree");
        Files.writeString(Path.of("block_fields_1_21_1.tsv"), String.join("\n", ordered) + "\n");

        var root = BuiltInRegistries.REGISTRY;
        var remaining = new HashSet<>(root.keySet());
        var aliases = new TreeSet<String>();
        var byId = new HashMap<ResourceLocation, String>();
        var rootRows = new TreeSet<String>();
        for (var field : BuiltInRegistries.class.getDeclaredFields()) {
            if (!matches(field, Registry.class)) continue;
            field.setAccessible(true);
            var registry = (Registry<?>)field.get(null);
            var id = registry.key().location();
            if (ResourceKey.createRegistryKey(id) != registry.key())
                throw new AssertionError("Registry key not interned: " + field);
            // The root is not an entry in itself. Both descriptors expose one object.
            if (registry == root) {
                aliases.add(field.getName());
                rootRows.add(row(field, id));
            } else if (root.get(id) != registry || !remaining.remove(id)) {
                throw new AssertionError("Unregistered or aliased registry: " + field);
            } else {
                byId.put(id, row(field, id));
            }
        }
        if (!root.key().location().equals(Registries.ROOT_REGISTRY_NAME)
                || !aliases.equals(Set.of("REGISTRY", "WRITABLE_REGISTRY")) || !remaining.isEmpty())
            throw new AssertionError("Root " + root.key() + ", aliases " + aliases + ", missing " + remaining);

        var tabs = BuiltInRegistries.CREATIVE_MODE_TAB;
        var missing = new HashSet<>(tabs.keySet());
        var keys = new TreeSet<String>();
        for (var field : CreativeModeTabs.class.getDeclaredFields()) {
            if (!matches(field, ResourceKey.class)) continue;
            field.setAccessible(true);
            var key = (ResourceKey<?>)field.get(null);
            var id = key.location();
            var tab = tabs.get(id);
            if (ResourceKey.create(Registries.CREATIVE_MODE_TAB, id) != key || tab == null
                    || tabs.getResourceKey(tab).orElseThrow() != key || !missing.remove(id))
                throw new AssertionError("Wrong or aliased creative tab key: " + field);
            keys.add(row(field, id));
        }
        if (keys.isEmpty() || !missing.isEmpty())
            throw new AssertionError("Incomplete creative tab fields, missing " + missing);

        var registries = new java.util.ArrayList<String>();
        for (var registry : root) registries.add(byId.get(registry.key().location()));
        if (registries.contains(null) || registries.size() != byId.size())
            throw new AssertionError("Root iteration differs from registered fields");
        registries.addAll(rootRows);
        Files.writeString(Path.of("builtin_registries_1_21_1.tsv"), String.join("\n", registries) + "\n");
        Files.writeString(Path.of("creative_tabs_1_21_1.tsv"), String.join("\n", keys) + "\n");
    }
}

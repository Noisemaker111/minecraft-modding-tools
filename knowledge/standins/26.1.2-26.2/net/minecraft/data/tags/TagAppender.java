package mmt.standin.net.minecraft.data.tags;

import java.util.Arrays;
import java.util.Collection;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

/**
 * 26.1.2's element-mapped tag appenders on 26.2.
 * In 26.1.2, map applies a supplied key extractor to entries and forwards tag ids unchanged.
 * The 26.2 appender still writes those same entries once they are keys. Its mapping layer was removed when providers
 * switched to resource keys, as described in NeoForge's 26.2 primer, "Tags Provider Changes"
 * (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md, CC BY 4.0).
 */
public final class TagAppender {

    private TagAppender() {}

    public static net.minecraft.data.tags.TagAppender map(net.minecraft.data.tags.TagAppender self, Function mapper) {
        return new Mapped(self, mapper);
    }

    public static net.minecraft.data.tags.TagAppender add(net.minecraft.data.tags.TagAppender self, Object value) {
        if (self instanceof Mapped mapped) {
            add(mapped.delegate, mapped.mapper.apply(value));
        } else {
            self.add((ResourceKey) value);
        }
        return self;
    }

    public static net.minecraft.data.tags.TagAppender add(net.minecraft.data.tags.TagAppender self, Object[] values) {
        return addAll(self, Arrays.stream(values));
    }

    public static net.minecraft.data.tags.TagAppender addOptional(net.minecraft.data.tags.TagAppender self, Object value) {
        if (self instanceof Mapped mapped) {
            // The old mapped appender's addOptional delegates to add after converting the value.
            add(mapped.delegate, mapped.mapper.apply(value));
        } else {
            self.addOptional((ResourceKey) value);
        }
        return self;
    }

    public static net.minecraft.data.tags.TagAppender addAll(net.minecraft.data.tags.TagAppender self, Collection values) {
        values.forEach(value -> add(self, value));
        return self;
    }

    public static net.minecraft.data.tags.TagAppender addAll(net.minecraft.data.tags.TagAppender self, Stream values) {
        values.forEach(value -> add(self, value));
        return self;
    }

    private static final class Mapped implements net.minecraft.data.tags.TagAppender {
        private final net.minecraft.data.tags.TagAppender delegate;
        private final Function mapper;

        Mapped(net.minecraft.data.tags.TagAppender delegate, Function mapper) {
            this.delegate = delegate;
            this.mapper = mapper;
        }

        @Override
        public net.minecraft.data.tags.TagAppender add(ResourceKey key) {
            return TagAppender.add(this, key);
        }

        @Override
        public net.minecraft.data.tags.TagAppender addOptional(ResourceKey key) {
            return TagAppender.addOptional(this, key);
        }

        @Override
        public net.minecraft.data.tags.TagAppender addTag(TagKey tag) {
            delegate.addTag(tag);
            return this;
        }

        @Override
        public net.minecraft.data.tags.TagAppender addOptionalTag(TagKey tag) {
            delegate.addOptionalTag(tag);
            return this;
        }
    }
}

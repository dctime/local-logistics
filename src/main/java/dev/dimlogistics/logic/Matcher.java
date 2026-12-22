package dev.dimlogistics.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

/** What an entry is about: one item, one item with exactly this data, a tag, a fluid, energy and so on. */
public final class Matcher {
    public enum Type implements StringRepresentable {
        ANY_ITEM(Resource.ITEM),
        ITEM(Resource.ITEM),
        ITEM_NBT(Resource.ITEM),
        ITEM_TAG(Resource.ITEM),
        ANY_FLUID(Resource.FLUID),
        FLUID(Resource.FLUID),
        FLUID_TAG(Resource.FLUID),
        ENERGY(Resource.ENERGY),
        ANY_CHEMICAL(Resource.CHEMICAL),
        CHEMICAL(Resource.CHEMICAL),
        SOURCE(Resource.SOURCE);

        public static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);
        public static final StreamCodec<ByteBuf, Type> STREAM_CODEC = ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], Type::ordinal);

        public final Resource resource;

        Type(Resource resource) {
            this.resource = resource;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final Codec<Matcher> CODEC = RecordCodecBuilder.create(i -> i.group(
            Type.CODEC.fieldOf("type").forGetter(Matcher::type),
            Codec.STRING.optionalFieldOf("id", "").forGetter(Matcher::id),
            ItemStack.OPTIONAL_CODEC.optionalFieldOf("sample", ItemStack.EMPTY).forGetter(Matcher::sample),
            Condition.CODEC.listOf().optionalFieldOf("conditions", List.of()).forGetter(Matcher::conditions)
    ).apply(i, Matcher::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, Matcher> STREAM_CODEC = StreamCodec.composite(
            Type.STREAM_CODEC, Matcher::type,
            ByteBufCodecs.STRING_UTF8, Matcher::id,
            ItemStack.OPTIONAL_STREAM_CODEC, Matcher::sample,
            Condition.STREAM_CODEC.apply(ByteBufCodecs.list(Condition.MAX)), Matcher::conditions,
            Matcher::new);

    private final Type type;
    private final String id;
    private final ItemStack sample;
    private final List<Condition> conditions;
    // Looked up once; the registries do not change while a world is open.
    private Item item;
    private Fluid fluid;
    private TagKey<Item> itemTag;
    private TagKey<Fluid> fluidTag;
    private ResourceLocation location;

    public Matcher(Type type, String id, ItemStack sample) {
        this(type, id, sample, List.of());
    }

    public Matcher(Type type, String id, ItemStack sample, List<Condition> conditions) {
        this.type = type;
        this.id = id;
        this.sample = sample.isEmpty() ? ItemStack.EMPTY : sample.copyWithCount(1);
        this.conditions = type == Type.ITEM_NBT ? List.copyOf(conditions.subList(0, Math.min(conditions.size(), Condition.MAX))) : List.of();
    }

    /** For data mode: the tests on the data; none means exactly the example's data. */
    public List<Condition> conditions() {
        return conditions;
    }

    public Matcher withConditions(List<Condition> conditions) {
        return new Matcher(type, id, sample, conditions);
    }

    public static Matcher of(Type type) {
        return new Matcher(type, "", ItemStack.EMPTY);
    }

    public static Matcher item(ItemStack stack) {
        return new Matcher(Type.ITEM, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack);
    }

    /** Exactly this stack, with all its data. */
    public static Matcher nbt(ItemStack stack) {
        return new Matcher(Type.ITEM_NBT, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack);
    }

    public static Matcher itemTag(ResourceLocation tag, ItemStack example) {
        return new Matcher(Type.ITEM_TAG, tag.toString(), example);
    }

    public static Matcher fluid(Fluid fluid) {
        return new Matcher(Type.FLUID, BuiltInRegistries.FLUID.getKey(fluid).toString(), ItemStack.EMPTY);
    }

    public static Matcher fluidTag(ResourceLocation tag) {
        return new Matcher(Type.FLUID_TAG, tag.toString(), ItemStack.EMPTY);
    }

    public static Matcher chemical(ResourceLocation id) {
        return new Matcher(Type.CHEMICAL, id.toString(), ItemStack.EMPTY);
    }

    public Type type() {
        return type;
    }

    public String id() {
        return id;
    }

    public ItemStack sample() {
        return sample;
    }

    public Resource resource() {
        return type.resource;
    }

    /** The same thing seen another way: as an item, as the exact stack, or as one of the item's tags. */
    public Matcher as(Type other, @Nullable ResourceLocation tag) {
        return new Matcher(other, other == Type.ITEM_TAG || other == Type.FLUID_TAG ? String.valueOf(tag) : id, sample, conditions);
    }

    public boolean test(Object key) {
        return switch (type) {
            case ANY_ITEM -> key instanceof ItemStack;
            case ITEM -> key instanceof ItemStack stack && stack.is(item());
            case ITEM_NBT -> key instanceof ItemStack stack && stack.is(item()) && Condition.all(conditions, stack, sample);
            case ITEM_TAG -> key instanceof ItemStack stack && stack.is(itemTag());
            case ANY_FLUID -> key instanceof FluidStack;
            case FLUID -> key instanceof FluidStack stack && stack.is(fluid());
            case FLUID_TAG -> key instanceof FluidStack stack && stack.is(fluidTag());
            case ENERGY -> key == Keys.ENERGY;
            case ANY_CHEMICAL -> key instanceof Keys.Chemical;
            case CHEMICAL -> key instanceof Keys.Chemical chemical && chemical.id().equals(location());
            case SOURCE -> key == Keys.SOURCE;
        };
    }

    public Item item() {
        if (item == null) {
            item = sample.isEmpty() ? BuiltInRegistries.ITEM.get(location()) : sample.getItem();
        }
        return item;
    }

    public Fluid fluid() {
        if (fluid == null) {
            fluid = BuiltInRegistries.FLUID.getOptional(location()).orElse(Fluids.EMPTY);
        }
        return fluid;
    }

    private TagKey<Item> itemTag() {
        if (itemTag == null) {
            itemTag = TagKey.create(Registries.ITEM, location());
        }
        return itemTag;
    }

    private TagKey<Fluid> fluidTag() {
        if (fluidTag == null) {
            fluidTag = TagKey.create(Registries.FLUID, location());
        }
        return fluidTag;
    }

    public ResourceLocation location() {
        if (location == null) {
            ResourceLocation parsed = ResourceLocation.tryParse(id);
            location = parsed == null ? ResourceLocation.withDefaultNamespace("air") : parsed;
        }
        return location;
    }

    /** A picture for the screen. */
    public ItemStack icon() {
        return switch (type) {
            case ANY_ITEM -> new ItemStack(Items.CHEST);
            case ITEM, ITEM_NBT -> sample.isEmpty() ? new ItemStack(item()) : sample;
            case ITEM_TAG -> sample.isEmpty() ? new ItemStack(Items.NAME_TAG) : sample;
            case ANY_FLUID, FLUID_TAG -> new ItemStack(Items.BUCKET);
            case FLUID -> fluid().getBucket() == Items.AIR ? new ItemStack(Items.BUCKET) : new ItemStack(fluid().getBucket());
            case ENERGY -> new ItemStack(Items.REDSTONE);
            case ANY_CHEMICAL, CHEMICAL -> new ItemStack(Items.GLASS_BOTTLE);
            case SOURCE -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("ars_nouveau", "source_gem"))
                    .map(ItemStack::new).orElse(new ItemStack(Items.AMETHYST_SHARD));
        };
    }

    /** A short name for tooltips. */
    public Component describe() {
        return switch (type) {
            case ANY_ITEM, ANY_FLUID, ENERGY, ANY_CHEMICAL, SOURCE ->
                    Component.translatable("matcher.dimensional_logistics." + type.getSerializedName());
            case ITEM -> new ItemStack(item()).getHoverName();
            case ITEM_NBT -> conditions.isEmpty() ? Component.translatable("matcher.dimensional_logistics.item_nbt", sample.getHoverName())
                    : Component.translatable("matcher.dimensional_logistics.item_conditions", new ItemStack(item()).getHoverName(), conditions.size());
            case ITEM_TAG, FLUID_TAG -> Component.literal("#" + id);
            case FLUID -> fluid().getFluidType().getDescription();
            case CHEMICAL -> Component.literal(id);
        };
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Matcher matcher && matcher.type == type && matcher.id.equals(id)
                && (type != Type.ITEM_NBT || ItemStack.isSameItemSameComponents(matcher.sample, sample) && matcher.conditions.equals(conditions));
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, id);
    }
}

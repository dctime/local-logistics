package dev.locallogistics.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * One test on the data of an item, such as "durability at least 100" or "sharpness at least 3". Conditions are
 * joined in order, each to the one before by and (the default) or by or; and binds first, as usual.
 */
public record Condition(Kind kind, String key, Op op, String value, boolean or) {
    public enum Kind implements StringRepresentable {
        /** What is left of the durability. */
        DURABILITY(Op.NUMBERS),
        /** The level of one enchantment, 0 when it is not there; on books the stored ones count too. */
        ENCHANTMENT(Op.NUMBERS),
        ENCHANTED(Op.PRESENCE),
        NAME(List.of(Op.EQ, Op.NE, Op.CONTAINS)),
        POTION(List.of(Op.EQ, Op.NE)),
        /** Any other piece of data: there or not, or the same as on the example. */
        DATA(List.of(Op.SAME, Op.DIFF, Op.HAS, Op.NOT));

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        public static final StreamCodec<ByteBuf, Kind> STREAM_CODEC = ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], Kind::ordinal);

        public final List<Op> ops;

        Kind(List<Op> ops) {
            this.ops = ops;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Op implements StringRepresentable {
        EQ("="), NE("≠"), LT("<"), LE("≤"), GT(">"), GE("≥"), HAS("✔"), NOT("✘"), CONTAINS("⊃"), SAME("≡"), DIFF("≢");

        static final List<Op> NUMBERS = List.of(GE, LE, EQ, NE, GT, LT);
        static final List<Op> PRESENCE = List.of(HAS, NOT);
        public static final Codec<Op> CODEC = StringRepresentable.fromEnum(Op::values);
        public static final StreamCodec<ByteBuf, Op> STREAM_CODEC = ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], Op::ordinal);

        public final String symbol;

        Op(String symbol) {
            this.symbol = symbol;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final int MAX = 8;

    public static final Codec<Condition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Kind.CODEC.fieldOf("kind").forGetter(Condition::kind),
            Codec.STRING.optionalFieldOf("key", "").forGetter(Condition::key),
            Op.CODEC.fieldOf("op").forGetter(Condition::op),
            Codec.STRING.optionalFieldOf("value", "").forGetter(Condition::value),
            Codec.BOOL.optionalFieldOf("or", false).forGetter(Condition::or)
    ).apply(i, Condition::new));

    public static final StreamCodec<ByteBuf, Condition> STREAM_CODEC = StreamCodec.composite(
            Kind.STREAM_CODEC, Condition::kind,
            ByteBufCodecs.stringUtf8(256), Condition::key,
            Op.STREAM_CODEC, Condition::op,
            ByteBufCodecs.stringUtf8(256), Condition::value,
            ByteBufCodecs.BOOL, Condition::or,
            Condition::new);

    public Condition {
        if (!kind.ops.contains(op)) {
            op = kind.ops.getFirst();
        }
    }

    public Condition withKind(Kind kind) {
        return new Condition(kind, "", kind.ops.getFirst(), "", or);
    }

    public Condition withKey(String key) {
        return new Condition(kind, key, op, value, or);
    }

    public Condition withOp(Op op) {
        return new Condition(kind, key, op, value, or);
    }

    public Condition withValue(String value) {
        return new Condition(kind, key, op, value, or);
    }

    public Condition withOr(boolean or) {
        return new Condition(kind, key, op, value, or);
    }

    /** Or-ed runs of and-ed conditions; an empty list asks for exactly the example's data. */
    public static boolean all(List<Condition> conditions, ItemStack stack, ItemStack example) {
        if (conditions.isEmpty()) {
            return ItemStack.isSameItemSameComponents(stack, example);
        }
        boolean run = true;
        for (int i = 0; i < conditions.size(); i++) {
            Condition condition = conditions.get(i);
            if (i > 0 && condition.or()) {
                if (run) {
                    return true;
                }
                run = true;
            }
            if (run && !condition.test(stack, example)) {
                run = false;
            }
        }
        return run;
    }

    public boolean test(ItemStack stack, ItemStack example) {
        return switch (kind) {
            case DURABILITY -> stack.isDamageableItem() && compare(stack.getMaxDamage() - stack.getDamageValue());
            case ENCHANTMENT -> compare(level(stack, key));
            case ENCHANTED -> (op == Op.HAS) == (!stack.getEnchantments().isEmpty()
                    || !stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty());
            case NAME -> {
                String name = stack.getHoverName().getString();
                yield switch (op) {
                    case NE -> !name.equals(value);
                    case CONTAINS -> name.toLowerCase(Locale.ROOT).contains(value.toLowerCase(Locale.ROOT));
                    default -> name.equals(value);
                };
            }
            case POTION -> {
                String potion = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion()
                        .flatMap(Holder::unwrapKey).map(k -> k.location().toString()).orElse("");
                yield (op == Op.EQ) == potion.equals(key);
            }
            case DATA -> {
                DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.tryParse(key));
                if (type == null) {
                    yield false;
                }
                yield switch (op) {
                    case HAS -> stack.has(type);
                    case NOT -> !stack.has(type);
                    case DIFF -> !Objects.equals(stack.get(type), example.get(type));
                    default -> Objects.equals(stack.get(type), example.get(type));
                };
            }
        };
    }

    public long number() {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private boolean compare(long have) {
        long want = number();
        return switch (op) {
            case EQ -> have == want;
            case NE -> have != want;
            case LT -> have < want;
            case LE -> have <= want;
            case GT -> have > want;
            default -> have >= want;
        };
    }

    public static int level(ItemStack stack, String id) {
        int level = 0;
        for (ItemEnchantments enchantments : List.of(stack.getEnchantments(),
                stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY))) {
            for (Map.Entry<Holder<Enchantment>, Integer> entry : enchantments.entrySet()) {
                if (entry.getKey().unwrapKey().map(k -> k.location().toString().equals(id)).orElse(false)) {
                    level = Math.max(level, entry.getValue());
                }
            }
        }
        return level;
    }
}

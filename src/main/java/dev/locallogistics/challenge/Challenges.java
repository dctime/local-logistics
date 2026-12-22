package dev.locallogistics.challenge;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.locallogistics.LocalLogistics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;

/**
 * Development only, never in the jar: a world of puzzles to solve with the mod. Stations stand in a row along x;
 * walking up to one shows its task, solving it turns its lamp green. /dlchallenge list | reset &lt;n&gt; | tp &lt;n&gt;.
 */
@EventBusSubscriber(modid = LocalLogistics.MOD_ID)
public final class Challenges {
    public static final String FOLDER = "dl_challenges";
    static final int Y = -60;
    static final int SPACING = 14;
    static final int FAR_Z = 55;

    record Station(String title, String sign, String goal, String hint, Consumer<Ctx> build, Predicate<Ctx> solved) {}

    record Ctx(ServerLevel level, int ox) {
        BlockPos at(int dx, int dy, int dz) {
            // Facing the station (south), +x is to the left; dx counts to the right.
            return new BlockPos(ox - dx, Y + dy, dz);
        }

        void set(int dx, int dy, int dz, Block block) {
            level.setBlock(at(dx, dy, dz), block.defaultBlockState(), 3);
        }

        void box(int dx, int dz, Block block, ItemStack... items) {
            set(dx, 0, dz, block);
            if (level.getBlockEntity(at(dx, 0, dz)) instanceof Container container) {
                int slot = 0;
                for (ItemStack item : items) {
                    int left = item.getCount();
                    while (left > 0 && slot < container.getContainerSize()) {
                        int part = Math.min(left, item.getMaxStackSize());
                        container.setItem(slot++, item.copyWithCount(part));
                        left -= part;
                    }
                }
                container.setChanged();
            }
        }

        int count(int dx, int dz, Predicate<ItemStack> what) {
            if (!(level.getBlockEntity(at(dx, 0, dz)) instanceof Container container)) {
                return -1;
            }
            int total = 0;
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty() && what.test(stack)) {
                    total += stack.getCount();
                }
            }
            return total;
        }

        int count(int dx, int dz, net.minecraft.world.item.Item item) {
            return count(dx, dz, stack -> stack.is(item));
        }

        boolean is(int dx, int dy, int dz, Block block) {
            return level.getBlockState(at(dx, dy, dz)).is(block);
        }

        AABB pen() {
            return new AABB(ox - 1, Y, 3, ox + 2, Y + 3, 6);
        }

        int loose(net.minecraft.world.item.Item item) {
            int total = 0;
            for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, pen().inflate(0.4))) {
                if (item == null || entity.getItem().is(item)) {
                    total += entity.getItem().getCount();
                }
            }
            return total;
        }

        void fence() {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = 2; dz <= 6; dz++) {
                    if (dx == -2 || dx == 2 || dz == 2 || dz == 6) {
                        set(dx, 0, dz, Blocks.OAK_FENCE);
                    }
                }
            }
        }

        void drop(ItemStack stack, double dx, double dz) {
            ItemEntity entity = new ItemEntity(level, ox + 1 - dx, Y + 0.2, dz, stack);
            entity.setDeltaMovement(0, 0, 0);
            entity.setUnlimitedLifetime();
            level.addFreshEntity(entity);
        }
    }

    private static ItemStack named(String name) {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.setHoverName(Component.literal(name));
        return sword;
    }

    private static boolean king(ItemStack stack) {
        return stack.is(Items.DIAMOND_SWORD) && stack.isEnchanted() && "王者之劍".equals(stack.getHoverName().getString());
    }

    static final List<Station> STATIONS = List.of(
            new Station("搬運入門", "木桶→箱子",
                    "把木桶裡的64個鐵錠全部搬進右邊的箱子",
                    "綁定兩個容器。木桶某一面「送出」任何物品,箱子某一面「接收」。",
                    c -> {
                        c.box(-2, 3, Blocks.BARREL, new ItemStack(Items.IRON_INGOT, 64));
                        c.box(2, 3, Blocks.CHEST);
                    },
                    c -> c.count(2, 3, Items.IRON_INGOT) == 64),
            new Station("保留", "留下16個煤",
                    "左邊箱子要剛好留下16個煤炭,其餘48個送到右邊",
                    "對送出清單裡的項目按右鍵設定數量:送出的數量就是「保留多少」。",
                    c -> {
                        c.box(-2, 3, Blocks.CHEST, new ItemStack(Items.COAL, 64));
                        c.box(2, 3, Blocks.CHEST);
                    },
                    c -> c.count(-2, 3, Items.COAL) == 16 && c.count(2, 3, Items.COAL) == 48),
            new Station("補到", "補到10支箭",
                    "發射器裡要剛好10支箭,不多不少(箱子剩118支)",
                    "接收清單裡項目的數量就是「補到多少」。",
                    c -> {
                        c.box(-2, 3, Blocks.CHEST, new ItemStack(Items.ARROW, 128));
                        c.level().setBlock(c.at(2, 0, 3), Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.UP), 3);
                    },
                    c -> c.count(2, 3, Items.ARROW) == 10 && c.count(-2, 3, Items.ARROW) == 118),
            new Station("自動熔爐", "粗鐵→鐵錠",
                    "把16個粗鐵燒成鐵錠,送進右邊的箱子",
                    "熔爐的上面放原料、側面放燃料、下面拿成品。每一面可以分開設定。",
                    c -> {
                        c.box(-3, 3, Blocks.CHEST, new ItemStack(Items.RAW_IRON, 16), new ItemStack(Items.COAL, 8));
                        c.level().setBlock(c.at(0, 0, 3), Blocks.FURNACE.defaultBlockState().setValue(AbstractFurnaceBlock.FACING, Direction.NORTH), 3);
                        c.box(3, 3, Blocks.CHEST);
                    },
                    c -> c.count(3, 3, Items.IRON_INGOT) >= 16),
            new Station("精確資料", "只要王者之劍",
                    "只把附魔的「王者之劍」送過去,另外3把劍留在左邊",
                    "用 NBT 模式:把王者之劍拿在手上,右鍵正二十面體開介面,按住 Shift 點「手上物品」。",
                    c -> {
                        ItemStack king = named("王者之劍");
                        king.enchant(Enchantments.SHARPNESS, 5);
                        ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
                        worn.setDamageValue(900);
                        c.box(-2, 3, Blocks.CHEST, new ItemStack(Items.DIAMOND_SWORD), worn, named("仿冒品"), king);
                        c.box(2, 3, Blocks.CHEST);
                    },
                    c -> c.count(2, 3, Challenges::king) == 1 && c.count(2, 3, stack -> true) == 1
                            && c.count(-2, 3, stack -> stack.is(Items.DIAMOND_SWORD)) == 3),
            new Station("標籤", "所有原木",
                    "把三種原木共48個送過去,鵝卵石和泥土留下",
                    "用標籤模式:#minecraft:logs 一次涵蓋所有木種。",
                    c -> {
                        c.box(-2, 3, Blocks.CHEST, new ItemStack(Items.OAK_LOG, 16), new ItemStack(Items.COBBLESTONE, 16),
                                new ItemStack(Items.BIRCH_LOG, 16), new ItemStack(Items.DIRT, 16), new ItemStack(Items.SPRUCE_LOG, 16));
                        c.box(2, 3, Blocks.CHEST);
                    },
                    c -> c.count(2, 3, stack -> stack.is(ItemTags.LOGS)) == 48 && c.count(2, 3, stack -> true) == 48),
            new Station("世界:挖掘", "挖掉石牆",
                    "把5×3的石牆全部挖掉,挖出來的鵝卵石收進左邊箱子",
                    "範圍模式點兩個角綁定石牆,在第7面「世界」設定送出。",
                    c -> {
                        for (int dx = -2; dx <= 2; dx++) {
                            for (int dy = 0; dy <= 2; dy++) {
                                c.set(dx, dy, 5, Blocks.STONE);
                            }
                        }
                        c.box(-4, 2, Blocks.CHEST);
                    },
                    c -> {
                        for (int dx = -2; dx <= 2; dx++) {
                            for (int dy = 0; dy <= 2; dy++) {
                                if (!c.is(dx, dy, 5, Blocks.AIR)) {
                                    return false;
                                }
                            }
                        }
                        return c.count(-4, 2, Items.COBBLESTONE) == 15;
                    }),
            new Station("世界:放置", "鋪滿玻璃",
                    "用箱子裡的9個玻璃,把黃色標記上方的3×3鋪滿",
                    "範圍模式可以點空氣。綁定那塊空間,在「世界」面設定接收玻璃。",
                    c -> {
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dz = 3; dz <= 5; dz++) {
                                c.set(dx, -1, dz, Blocks.YELLOW_CONCRETE);
                            }
                        }
                        c.box(-4, 4, Blocks.CHEST, new ItemStack(Items.GLASS, 9));
                    },
                    c -> {
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dz = 3; dz <= 5; dz++) {
                                if (!c.is(dx, 0, dz, Blocks.GLASS)) {
                                    return false;
                                }
                            }
                        }
                        return true;
                    }),
            new Station("掉落物:撿起", "撿乾淨",
                    "把圍欄裡的20個綠寶石和10個蘋果全部收進右邊箱子",
                    "第8面「掉落物」設定送出,就是把那裡地上的東西撿起來。",
                    c -> {
                        c.fence();
                        for (int i = 0; i < 4; i++) {
                            c.drop(new ItemStack(Items.EMERALD, 5), -0.5 + i % 2 * 2, 3.5 + i);
                        }
                        c.drop(new ItemStack(Items.APPLE, 6), 1.5, 4.5);
                        c.drop(new ItemStack(Items.APPLE, 4), 0.5, 5.5);
                        c.box(4, 4, Blocks.CHEST);
                    },
                    c -> c.loose(null) == 0 && c.count(4, 4, Items.EMERALD) == 20 && c.count(4, 4, Items.APPLE) == 10),
            new Station("掉落物:丟出", "丟進圍欄",
                    "把箱子裡16個蘋果全部丟到圍欄內的地上",
                    "「掉落物」面設定接收,東西就會被丟在綁定的地方。",
                    c -> {
                        c.fence();
                        c.box(-4, 4, Blocks.CHEST, new ItemStack(Items.APPLE, 16));
                    },
                    c -> c.loose(Items.APPLE) == 16 && c.count(-4, 4, Items.APPLE) == 0),
            new Station("流體", "搬岩漿",
                    "把左邊鍋釜裡的岩漿移到右邊的空鍋釜",
                    "加入項目時按「任何流體」,或在名稱欄輸入 minecraft:lava。",
                    c -> {
                        c.set(-2, 0, 3, Blocks.LAVA_CAULDRON);
                        c.set(2, 0, 3, Blocks.CAULDRON);
                    },
                    c -> c.is(2, 0, 3, Blocks.LAVA_CAULDRON) && c.is(-2, 0, 3, Blocks.CAULDRON)),
            new Station("平均分配", "每桶30個",
                    "90個金錠平均分到三個木桶,每桶剛好30個",
                    "看看網路介面右上角的分配方式。",
                    c -> {
                        c.box(-4, 3, Blocks.CHEST, new ItemStack(Items.GOLD_INGOT, 90));
                        c.box(0, 5, Blocks.BARREL);
                        c.box(2, 5, Blocks.BARREL);
                        c.box(4, 5, Blocks.BARREL);
                    },
                    c -> c.count(0, 5, Items.GOLD_INGOT) == 30 && c.count(2, 5, Items.GOLD_INGOT) == 30 && c.count(4, 5, Items.GOLD_INGOT) == 30),
            new Station("最近優先", "先塞滿漏斗",
                    "384個麵包先塞滿旁邊的漏斗(320個),剩下64個才去遠處的箱子",
                    "平均分配會兩邊各給一半。換一種分配方式試試。",
                    c -> {
                        c.box(-4, 3, Blocks.BARREL, new ItemStack(Items.BREAD, 384));
                        c.box(-2, 3, Blocks.HOPPER);
                        c.box(4, 6, Blocks.CHEST);
                    },
                    c -> c.count(-2, 3, Items.BREAD) == 320 && c.count(4, 6, Items.BREAD) == 64),
            new Station("遠距連結", "送到55格外",
                    "32個鑽石要送到正前方55格外、海燈籠柱旁的箱子",
                    "綁定範圍只有32格。在遠處箱子附近放第二顆正二十面體,再把它綁進第一顆的網路(它只有一個面)。",
                    c -> {
                        c.box(0, 3, Blocks.CHEST, new ItemStack(Items.DIAMOND, 32));
                        for (int dx = -3; dx <= 3; dx++) {
                            for (int dz = FAR_Z - 3; dz <= FAR_Z + 3; dz++) {
                                c.set(dx, -1, dz, Blocks.SMOOTH_STONE);
                                for (int dy = 0; dy <= 6; dy++) {
                                    c.set(dx, dy, dz, Blocks.AIR);
                                }
                            }
                        }
                        c.box(0, FAR_Z, Blocks.CHEST);
                        for (int dy = 0; dy <= 5; dy++) {
                            c.set(1, dy, FAR_Z, Blocks.SEA_LANTERN);
                        }
                    },
                    c -> c.count(0, FAR_Z, Items.DIAMOND) == 32));

    private static final Map<UUID, Integer> AT = new HashMap<>();
    private static int[] known;
    private static MinecraftServer knownServer;

    private Challenges() {}

    public static boolean isChallengeWorld(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString().equals(FOLDER);
    }

    static Ctx ctx(ServerLevel level, int index) {
        return new Ctx(level, -index * SPACING);
    }

    /** Clears and builds one station again. */
    public static void build(ServerLevel level, int index) {
        Ctx c = ctx(level, index);
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, new AABB(c.ox() - 7, Y - 1, -3, c.ox() + 8, Y + 8, 10))) {
            entity.discard();
        }
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -1; dz <= 8; dz++) {
                c.set(dx, -1, dz, Blocks.SMOOTH_STONE);
                for (int dy = 0; dy <= 6; dy++) {
                    c.set(dx, dy, dz, Blocks.AIR);
                }
            }
        }
        Station station = STATIONS.get(index);
        station.build().accept(c);
        level.setBlock(c.at(-4, 0, 0), Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8), 3);
        if (level.getBlockEntity(c.at(-4, 0, 0)) instanceof SignBlockEntity sign) {
            SignText text = new SignText()
                    .setMessage(0, Component.literal("第" + (index + 1) + "關"))
                    .setMessage(1, Component.literal(station.title()))
                    .setMessage(2, Component.literal(station.sign()))
                    .setHasGlowingText(true);
            sign.setText(text, true);
            sign.setText(text, false);
            sign.setChanged();
        }
        lamp(c, false);
        if (known != null) {
            known[index] = -1;
        }
    }

    public static ItemStack handbook() {
        List<Component> pages = new ArrayList<>();
        pages.add((Component.literal("區域物流 挑戰關卡\n\n共" + STATIONS.size() + "關,往右排成一排,每14格一關。\n\n走到關卡前,動作列會顯示題目。完成時前面地上的紅色條會變綠。\n\n指令:\n/dlchallenge list\n/dlchallenge tp 編號\n/dlchallenge reset 編號")));
        for (int i = 0; i < STATIONS.size(); i++) {
            Station s = STATIONS.get(i);
            pages.add((Component.literal("第" + (i + 1) + "關 " + s.title() + "\n\n" + s.goal() + "\n\n提示:" + s.hint())));
        }
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        net.minecraft.nbt.CompoundTag tag = book.getOrCreateTag();
        tag.putString("title", "挑戰手冊");
        tag.putString("author", "區域物流");
        tag.putBoolean("resolved", true);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (Component page : pages) {
            list.add(net.minecraft.nbt.StringTag.valueOf(Component.Serializer.toJson(page)));
        }
        tag.put("pages", list);
        return book;
    }

    /** The whole world, once, when it is new. */
    public static void generate(MinecraftServer server, ServerPlayer player) {
        ServerLevel level = server.overworld();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.setDayTime(6000);
        for (int i = 0; i < STATIONS.size(); i++) {
            build(level, i);
        }
        level.setDefaultSpawnPos(new BlockPos(0, Y, -6), 0);
        player.getInventory().clearContent();
        // They do not stack: one per slot, the hotbar and the row above it.
        player.getInventory().setItem(0, new ItemStack(LocalLogistics.ICOSAHEDRON_ITEM.get()));
        player.getInventory().setItem(1, new ItemStack(LocalLogistics.TOME.get()));
        player.getInventory().setItem(2, handbook());
        for (int slot = 3; slot < 18; slot++) {
            player.getInventory().setItem(slot, new ItemStack(LocalLogistics.ICOSAHEDRON_ITEM.get()));
        }
        player.teleportTo(level, 0.5, Y, -5.5, 0, 10);
    }

    @SubscribeEvent
    static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0 || !isChallengeWorld(server)) {
            return;
        }
        if (known == null || knownServer != server) {
            known = new int[STATIONS.size()];
            java.util.Arrays.fill(known, -1);
            knownServer = server;
            AT.clear();
        }
        ServerLevel level = server.overworld();
        for (int i = 0; i < STATIONS.size(); i++) {
            Ctx c = ctx(level, i);
            if (!level.isLoaded(c.at(0, 0, 3)) || !level.isLoaded(c.at(-4, 0, 0))) {
                continue;
            }
            boolean solved;
            try {
                solved = STATIONS.get(i).solved().test(c);
            } catch (RuntimeException e) {
                solved = false;
            }
            int now = solved ? 1 : 0;
            if (known[i] == now) {
                continue;
            }
            boolean announce = known[i] == 0 && solved;
            known[i] = now;
            lamp(c, solved);
            if (announce) {
                int done = 0;
                for (int k : known) {
                    done += k == 1 ? 1 : 0;
                }
                String text = "§a✔ 第" + (i + 1) + "關「" + STATIONS.get(i).title() + "」完成!(" + done + "/" + STATIONS.size() + ")";
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    player.sendSystemMessage(Component.literal(text));
                    if (done == STATIONS.size()) {
                        player.sendSystemMessage(Component.literal("§6§l全部完成!你已經精通區域物流了。"));
                    }
                    level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
                }
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            int station = stationAt(player.getX(), player.getZ());
            Integer before = AT.put(player.getUUID(), station);
            if (station >= 0 && (before == null || before != station)) {
                Station s = STATIONS.get(station);
                String state = known[station] == 1 ? " §a✔" : "";
                player.displayClientMessage(Component.literal("§e第" + (station + 1) + "關 " + s.title() + "§r:" + s.goal() + state), true);
            }
        }
    }

    /** Red or green strip in the floor in front of a station. */
    static void lamp(Ctx c, boolean solved) {
        for (int dx = -1; dx <= 1; dx++) {
            c.set(dx, -1, 0, solved ? Blocks.LIME_CONCRETE : Blocks.RED_CONCRETE);
        }
    }

    static int stationAt(double x, double z) {
        int index = (int) Math.round(-(x - 0.5) / SPACING);
        if (index < 0 || index >= STATIONS.size() || Math.abs(x - 0.5 + index * SPACING) > 7) {
            return -1;
        }
        return z >= -10 && z <= 10 || index == STATIONS.size() - 1 && Math.abs(z - FAR_Z) <= 6 ? index : -1;
    }

    @SubscribeEvent
    static void onCommands(RegisterCommandsEvent event) {
        int n = STATIONS.size();
        event.getDispatcher().register(Commands.literal("dlchallenge").requires(source -> source.hasPermission(2))
                .then(Commands.literal("list").executes(c -> list(c.getSource())))
                .then(Commands.literal("reset").then(Commands.argument("n", IntegerArgumentType.integer(1, n)).executes(c -> {
                    if (!isChallengeWorld(c.getSource().getServer())) {
                        c.getSource().sendFailure(Component.literal("這不是挑戰關卡世界"));
                        return 0;
                    }
                    int index = IntegerArgumentType.getInteger(c, "n") - 1;
                    build(c.getSource().getServer().overworld(), index);
                    c.getSource().sendSuccess(() -> Component.literal("第" + (index + 1) + "關已重置"), false);
                    return 1;
                })))
                .then(Commands.literal("tp").then(Commands.argument("n", IntegerArgumentType.integer(1, n)).executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    int index = IntegerArgumentType.getInteger(c, "n") - 1;
                    player.teleportTo(c.getSource().getServer().overworld(), -index * SPACING + 0.5, Y, -5.5, 0, 10);
                    return 1;
                }))));
    }

    private static int list(CommandSourceStack source) {
        for (int i = 0; i < STATIONS.size(); i++) {
            boolean done = known != null && known[i] == 1;
            String line = (done ? "§a✔ " : "§7□ ") + "第" + (i + 1) + "關 " + STATIONS.get(i).title() + "§r:" + STATIONS.get(i).goal();
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }
}

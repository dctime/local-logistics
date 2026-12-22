package dev.locallogistics.gametest;

import com.hollingsworth.arsnouveau.api.source.ISourceCap;
import dev.locallogistics.LocalLogistics;
import dev.locallogistics.compat.ChemicalCompat;
import dev.locallogistics.compat.Mods;
import dev.locallogistics.compat.SourceCompat;
import dev.locallogistics.core.IcosahedronBlockEntity;
import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Face;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.Matcher;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.Selection;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Chemicals, energy and source, with the real blocks of Mekanism and Ars Nouveau. Passes trivially when they are not there. */
@GameTestHolder(LocalLogistics.MOD_ID)
@PrefixGameTestTemplate(false)
public class CompatGameTests {
    private static final BlockPos HUB = new BlockPos(3, 3, 3);
    private static final BlockPos A = new BlockPos(1, 1, 1);
    private static final BlockPos B = new BlockPos(5, 1, 5);

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
    }

    /** Mekanism keeps the default side settings on the item, so put the block down the way a player would. */
    private static void placeLikePlayer(GameTestHelper helper, BlockPos at, String id) {
        Block block = block(id);
        helper.setBlock(at, block);
        net.minecraft.world.level.block.entity.BlockEntity entity = helper.getBlockEntity(at);
        entity.applyComponentsFromItemStack(new net.minecraft.world.item.ItemStack(block));
        entity.setChanged();
    }

    private static IcosahedronBlockEntity hub(GameTestHelper helper) {
        helper.setBlock(HUB, LocalLogistics.ICOSAHEDRON.get());
        return helper.getBlockEntity(HUB);
    }

    /** The same rules on all six sides, so that whichever side the block lets things in or out works. */
    private static void bind(GameTestHelper helper, IcosahedronBlockEntity hub, BlockPos at, boolean send, Entry entry) {
        NetworkConfig config = hub.config().add(Selection.single(helper.absolutePos(at)));
        Node node = config.nodes().getLast();
        FaceRules rules = send ? new FaceRules(List.of(entry), List.of()) : new FaceRules(List.of(), List.of(entry));
        for (Direction side : Direction.values()) {
            node = node.withRules(Face.of(side), rules);
        }
        hub.setConfig(config.edit(node));
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void movesChemicals(GameTestHelper helper) {
        if (!Mods.MEKANISM) {
            helper.succeed();
            return;
        }
        IcosahedronBlockEntity hub = hub(helper);
        placeLikePlayer(helper, A, "mekanism:basic_chemical_tank");
        placeLikePlayer(helper, B, "mekanism:basic_chemical_tank");
        helper.runAfterDelay(5, () -> {
            Mek.fill(helper, A, 4000);
            bind(helper, hub, A, true, Entry.of(Matcher.of(Matcher.Type.ANY_CHEMICAL), true));
            bind(helper, hub, B, false, Entry.of(Matcher.of(Matcher.Type.ANY_CHEMICAL), false));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(Mek.chemicalIn(helper, B) == 4000, "receiver has " + Mek.chemicalIn(helper, B));
            helper.assertTrue(Mek.chemicalIn(helper, A) == 0, "sender has " + Mek.chemicalIn(helper, A));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void fillsChemicalsUpTo(GameTestHelper helper) {
        if (!Mods.MEKANISM) {
            helper.succeed();
            return;
        }
        IcosahedronBlockEntity hub = hub(helper);
        placeLikePlayer(helper, A, "mekanism:basic_chemical_tank");
        placeLikePlayer(helper, B, "mekanism:basic_chemical_tank");
        helper.runAfterDelay(5, () -> {
            Mek.fill(helper, A, 4000);
            bind(helper, hub, A, true, Entry.of(Matcher.of(Matcher.Type.ANY_CHEMICAL), true));
            bind(helper, hub, B, false, Entry.of(Matcher.chemical(ResourceLocation.fromNamespaceAndPath("mekanism", "hydrogen")), false).withAmount(300));
        });
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(Mek.chemicalIn(helper, B) == 300, "receiver has " + Mek.chemicalIn(helper, B));
            helper.assertTrue(Mek.chemicalIn(helper, A) == 3700, "sender has " + Mek.chemicalIn(helper, A));
            helper.succeed();
        });
    }

    private static IEnergyStorage energy(GameTestHelper helper, BlockPos at, boolean input) {
        IEnergyStorage any = null;
        for (Direction side : Direction.values()) {
            IEnergyStorage storage = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(at), side);
            if (storage != null) {
                any = storage;
                if (input ? storage.canReceive() : storage.canExtract()) {
                    return storage;
                }
            }
        }
        if (any == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no energy storage at " + at);
        }
        return any;
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void movesEnergy(GameTestHelper helper) {
        if (!Mods.MEKANISM) {
            helper.succeed();
            return;
        }
        IcosahedronBlockEntity hub = hub(helper);
        placeLikePlayer(helper, A, "mekanism:basic_energy_cube");
        placeLikePlayer(helper, B, "mekanism:basic_energy_cube");
        int[] put = {-1};
        helper.runAfterDelay(5, () -> {
            put[0] = energy(helper, A, true).receiveEnergy(100000, false);
            helper.assertTrue(put[0] > 0, "cube took energy");
            bind(helper, hub, A, true, Entry.of(Matcher.of(Matcher.Type.ENERGY), true));
            bind(helper, hub, B, false, Entry.of(Matcher.of(Matcher.Type.ENERGY), false));
        });
        helper.succeedWhen(() -> {
            int there = energy(helper, B, false).getEnergyStored();
            int left = energy(helper, A, false).getEnergyStored();
            helper.assertTrue(put[0] > 0 && there == put[0] && left == 0, "moved " + there + " of " + put[0] + ", left " + left);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void movesSource(GameTestHelper helper) {
        if (!Mods.ARS) {
            helper.succeed();
            return;
        }
        IcosahedronBlockEntity hub = hub(helper);
        helper.setBlock(A, block("ars_nouveau:source_jar"));
        helper.setBlock(B, block("ars_nouveau:source_jar"));
        int put = Ars.put(helper, A, 5000);
        helper.assertTrue(put > 0, "jar took source");
        bind(helper, hub, A, true, Entry.of(Matcher.of(Matcher.Type.SOURCE), true));
        bind(helper, hub, B, false, Entry.of(Matcher.of(Matcher.Type.SOURCE), false).withAmount(2000));
        helper.succeedWhen(() -> {
            int there = Ars.in(helper, B);
            int left = Ars.in(helper, A);
            helper.assertTrue(there == 2000 && left == put - 2000, "jar has " + there + ", left " + left + " of " + put);
        });
    }
    /** Touches Mekanism classes, so only loaded when Mekanism is there. */
    private static final class Mek {
        static IChemicalHandler chemicals(GameTestHelper helper, BlockPos at) {
            for (Direction side : Direction.values()) {
                IChemicalHandler handler = helper.getLevel().getCapability(ChemicalCompat.CAP, helper.absolutePos(at), side);
                if (handler != null) {
                    return handler;
                }
            }
            throw new net.minecraft.gametest.framework.GameTestAssertException("no chemical handler at " + at);
        }

        static long chemicalIn(GameTestHelper helper, BlockPos at) {
            IChemicalHandler handler = chemicals(helper, at);
            long total = 0;
            for (int tank = 0; tank < handler.getChemicalTanks(); tank++) {
                total += handler.getChemicalInTank(tank).getAmount();
            }
            return total;
        }

        static ChemicalStack hydrogen(long amount) {
            return new ChemicalStack(MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.fromNamespaceAndPath("mekanism", "hydrogen")), amount);
        }


        static void fill(GameTestHelper helper, BlockPos at, long amount) {
            ChemicalStack rest = chemicals(helper, at).insertChemical(hydrogen(amount), Action.EXECUTE);
            helper.assertTrue(rest.isEmpty(), "tank took the hydrogen");
        }
    }

    /** Touches Ars Nouveau classes, so only loaded when Ars Nouveau is there. */
    private static final class Ars {
        static ISourceCap source(GameTestHelper helper, BlockPos at) {
            for (Direction side : Direction.values()) {
                ISourceCap cap = helper.getLevel().getCapability(SourceCompat.CAP, helper.absolutePos(at), side);
                if (cap != null) {
                    return cap;
                }
            }
            throw new net.minecraft.gametest.framework.GameTestAssertException("no source at " + at);
        }


        static int put(GameTestHelper helper, BlockPos at, int amount) {
            return source(helper, at).receiveSource(amount, false);
        }

        static int in(GameTestHelper helper, BlockPos at) {
            return source(helper, at).getSource();
        }
    }
}

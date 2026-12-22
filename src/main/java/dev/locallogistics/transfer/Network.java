package dev.locallogistics.transfer;

import dev.locallogistics.Config;
import dev.locallogistics.compat.ChemicalCompat;
import dev.locallogistics.compat.SourceCompat;
import dev.locallogistics.core.IcosahedronBlockEntity;
import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Face;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.Resource;
import dev.locallogistics.logic.Selection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;

/**
 * What an icosahedron does on the server: every tick it moves whatever can be moved, as fast as the places allow.
 * When nothing moved it waits a little longer each time, up to a few ticks, so that idle networks cost next to nothing.
 */
public final class Network {
    private static final String DROPPED = "local_logistics_dropped";
    private static final Resource[] RESOURCES = Resource.values();

    private record CapKey(BlockCapability<?, ?> capability, BlockPos pos, Direction side) {}

    private final IcosahedronBlockEntity hub;
    final FlowStats flows = new FlowStats();
    final Router router = new Router(this);
    private final Map<CapKey, BlockCapabilityCache<?, Direction>> caches = new HashMap<>();
    /** Where the block entities in each area are; areas can be far too big to look at every block. */
    private final Map<Integer, List<BlockPos>> areaBlockEntities = new HashMap<>();
    private final Map<Long, Integer> cursors = new HashMap<>();
    private long ticks;
    private int sleep;
    private int idle;

    public Network(IcosahedronBlockEntity hub) {
        this.hub = hub;
    }

    public ServerLevel level() {
        return (ServerLevel) hub.getLevel();
    }

    public BlockPos hubPos() {
        return hub.getBlockPos();
    }

    public Vec3 center() {
        return Vec3.atCenterOf(hub.getBlockPos());
    }

    public NetworkConfig config() {
        return hub.config();
    }

    public List<Flow> flows() {
        return flows.snapshot();
    }

    /** After the settings changed. */
    public void invalidate() {
        caches.clear();
        areaBlockEntities.clear();
        dropSpots.clear();
        wake();
    }

    public void wake() {
        sleep = 0;
        idle = 0;
    }

    public void tick() {
        ticks++;
        if (flows.tick()) {
            hub.sendFlows(flows.snapshot());
        }
        if (!config().enabled()) {
            return;
        }
        if (ticks % 100 == 0) {
            areaBlockEntities.clear();
            dropSpots.clear();
        }
        if (sleep > 0) {
            sleep--;
            return;
        }
        boolean moved = false;
        List<Provider> providers = new ArrayList<>();
        List<Receiver> receivers = new ArrayList<>();
        for (Resource resource : RESOURCES) {
            if (!resource.available()) {
                continue;
            }
            providers.clear();
            receivers.clear();
            collect(resource, providers, receivers, false);
            if (!providers.isEmpty() && !receivers.isEmpty()) {
                moved |= router.run(providers, receivers);
            }
        }
        if (moved) {
            idle = 0;
        } else {
            idle = Math.min(idle + 1, 3);
            sleep = (1 << idle) - 1;
        }
    }

    public boolean active(Node node) {
        Selection selection = node.selection();
        if (!selection.inRange(hubPos(), Config.range())) {
            return false;
        }
        AABB box = selection.box();
        return level().hasChunksAt((int) box.minX, (int) box.minZ, (int) box.maxX - 1, (int) box.maxZ - 1);
    }

    @Nullable
    private Network linked(Node node) {
        BlockPos pos = node.selection().a();
        if (pos.equals(hubPos()) || !level().isLoaded(pos)) {
            return null;
        }
        return level().getBlockEntity(pos) instanceof IcosahedronBlockEntity other ? other.network() : null;
    }

    /** The places of this network that give or take, for one kind of thing. Links are left out for other networks. */
    void collect(Resource resource, List<Provider> providers, List<Receiver> receivers, boolean forOthers) {
        for (Node node : config().nodes()) {
            if ((forOthers && node.isLink()) || !active(node)) {
                continue;
            }
            for (Map.Entry<Face, FaceRules> face : node.faces().entrySet()) {
                List<Entry> send = only(face.getValue().send(), resource);
                List<Entry> receive = only(face.getValue().receive(), resource);
                if (send.isEmpty() && receive.isEmpty()) {
                    continue;
                }
                addPorts(resource, node, face.getKey(), send, receive, providers, receivers);
            }
        }
    }

    private void addPorts(Resource resource, Node node, Face face, List<Entry> send, List<Entry> receive,
                          List<Provider> providers, List<Receiver> receivers) {
        switch (face) {
            case LINK -> {
                Network other = linked(node);
                if (other == null) {
                    return;
                }
                List<Provider> theirProviders = new ArrayList<>();
                List<Receiver> theirReceivers = new ArrayList<>();
                other.collect(resource, theirProviders, theirReceivers, true);
                if (!send.isEmpty() && !theirProviders.isEmpty()) {
                    providers.add(new LinkPorts.Out(node, send, theirProviders));
                }
                if (!receive.isEmpty() && !theirReceivers.isEmpty()) {
                    receivers.add(new LinkPorts.In(node, receive, other, theirReceivers));
                }
            }
            case WORLD -> {
                if (resource == Resource.ITEM) {
                    if (!send.isEmpty()) {
                        providers.add(new WorldPorts.Breaker(this, node, send));
                    }
                    if (!receive.isEmpty()) {
                        receivers.add(new WorldPorts.Placer(this, node, receive));
                    }
                }
            }
            case DROPS -> {
                if (resource == Resource.ITEM) {
                    if (!send.isEmpty()) {
                        providers.add(new DropPorts.Out(this, node, send));
                    }
                    if (!receive.isEmpty()) {
                        receivers.add(new DropPorts.In(this, node, receive));
                    }
                }
            }
            default -> {
                Direction side = face.direction;
                if (!send.isEmpty()) {
                    Provider provider = provider(resource, node, side, send);
                    if (provider != null) {
                        providers.add(provider);
                    }
                }
                if (!receive.isEmpty()) {
                    Receiver receiver = receiver(resource, node, side, receive);
                    if (receiver != null) {
                        receivers.add(receiver);
                    }
                }
            }
        }
    }

    @Nullable
    private Provider provider(Resource resource, Node node, Direction side, List<Entry> entries) {
        return switch (resource) {
            case ITEM -> {
                var handlers = handlers(Capabilities.ItemHandler.BLOCK, node, side);
                yield handlers.isEmpty() ? null : new ItemPorts.Out(this, node, entries, handlers);
            }
            case FLUID -> {
                var handlers = handlers(Capabilities.FluidHandler.BLOCK, node, side);
                yield handlers.isEmpty() ? null : new FluidPorts.Out(node, entries, handlers);
            }
            case ENERGY -> {
                var handlers = handlers(Capabilities.EnergyStorage.BLOCK, node, side);
                yield handlers.isEmpty() ? null : new EnergyPorts.Out(node, entries, handlers);
            }
            case CHEMICAL -> ChemicalCompat.provider(this, node, side, entries);
            case SOURCE -> SourceCompat.provider(this, node, side, entries);
        };
    }

    @Nullable
    private Receiver receiver(Resource resource, Node node, Direction side, List<Entry> entries) {
        return switch (resource) {
            case ITEM -> {
                var handlers = handlers(Capabilities.ItemHandler.BLOCK, node, side);
                yield handlers.isEmpty() ? null : new ItemPorts.In(node, entries, handlers);
            }
            case FLUID -> {
                var handlers = handlers(Capabilities.FluidHandler.BLOCK, node, side);
                yield handlers.isEmpty() ? null : new FluidPorts.In(node, entries, handlers);
            }
            case ENERGY -> {
                var handlers = handlers(Capabilities.EnergyStorage.BLOCK, node, side);
                yield handlers.isEmpty() ? null : new EnergyPorts.In(node, entries, handlers);
            }
            case CHEMICAL -> ChemicalCompat.receiver(this, node, side, entries);
            case SOURCE -> SourceCompat.receiver(this, node, side, entries);
        };
    }

    private static List<Entry> only(List<Entry> entries, Resource resource) {
        if (entries.isEmpty()) {
            return entries;
        }
        List<Entry> kept = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            if (entry.matcher().resource() == resource) {
                kept.add(entry);
            }
        }
        return kept;
    }

    /** What the blocks of a place offer on one side. Each handler only once, even if several blocks share it. */
    public <T> List<T> handlers(BlockCapability<T, Direction> capability, Node node, Direction side) {
        List<T> found = new ArrayList<>(2);
        Selection selection = node.selection();
        if (selection.kind() == Selection.Kind.AREA) {
            for (BlockPos pos : areaBlockEntities(node)) {
                addHandler(capability, pos, side, found);
            }
        } else {
            selection.forEach(pos -> addHandler(capability, pos, side, found));
        }
        return found;
    }

    @SuppressWarnings("unchecked")
    private <T> void addHandler(BlockCapability<T, Direction> capability, BlockPos pos, Direction side, List<T> found) {
        BlockCapabilityCache<T, Direction> cache = (BlockCapabilityCache<T, Direction>) caches.computeIfAbsent(
                new CapKey(capability, pos.immutable(), side), key -> BlockCapabilityCache.create(capability, level(), key.pos(), side));
        T handler = cache.getCapability();
        if (handler == null) {
            return;
        }
        for (T there : found) {
            if (there == handler) {
                return;
            }
        }
        found.add(handler);
    }

    private List<BlockPos> areaBlockEntities(Node node) {
        return areaBlockEntities.computeIfAbsent(node.id(), id -> {
            List<BlockPos> found = new ArrayList<>();
            Selection selection = node.selection();
            AABB box = selection.box();
            for (int cx = ((int) box.minX) >> 4; cx <= ((int) box.maxX - 1) >> 4; cx++) {
                for (int cz = ((int) box.minZ) >> 4; cz <= ((int) box.maxZ - 1) >> 4; cz++) {
                    LevelChunk chunk = level().getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) {
                        continue;
                    }
                    for (BlockEntity entity : chunk.getBlockEntities().values()) {
                        if (selection.contains(entity.getBlockPos()) && entity != hub) {
                            found.add(entity.getBlockPos());
                        }
                    }
                }
            }
            return found;
        });
    }

    /**
     * The next few blocks of a place, going round: small places are looked at whole every time,
     * large ones a part each tick. Bottom layers come first.
     */
    List<BlockPos> sweep(Node node, int purpose, int most) {
        Selection selection = node.selection();
        int size = selection.size();
        List<BlockPos> positions = new ArrayList<>(Math.min(size, most));
        if (size <= most) {
            for (int i = 0; i < size; i++) {
                positions.add(at(selection, i));
            }
            return positions;
        }
        long key = ((long) node.id() << 3) | purpose;
        int start = cursors.getOrDefault(key, 0) % size;
        for (int i = 0; i < most; i++) {
            positions.add(at(selection, (start + i) % size));
        }
        cursors.put(key, (start + most) % size);
        return positions;
    }

    private static BlockPos at(Selection selection, int index) {
        return switch (selection.kind()) {
            case CONNECTED -> selection.blocks().get(index);
            case AREA -> {
                BlockPos a = selection.a();
                BlockPos b = selection.b();
                int sx = b.getX() - a.getX() + 1;
                int sz = b.getZ() - a.getZ() + 1;
                yield a.offset(index % sx, index / (sx * sz), (index / sx) % sz);
            }
            default -> selection.a();
        };
    }

    private final Map<Integer, List<Vec3>> dropSpots = new HashMap<>();
    private final Map<Integer, Integer> dropCursors = new HashMap<>();
    private static final int MAX_DROP_SPOTS = 4096;

    /**
     * Where things can be dropped in a place: one spot on the ground of every column, the lowest open block
     * of the column inside the place. Very wide places use every few columns.
     */
    List<Vec3> dropSpots(Node node) {
        return dropSpots.computeIfAbsent(node.id(), id -> {
            AABB box = node.selection().box();
            int minX = (int) Math.floor(box.minX);
            int minY = (int) Math.floor(box.minY);
            int minZ = (int) Math.floor(box.minZ);
            int sx = (int) Math.round(box.getXsize());
            int sy = (int) Math.round(box.getYsize());
            int sz = (int) Math.round(box.getZsize());
            int step = 1;
            while ((long) ((sx + step - 1) / step) * ((sz + step - 1) / step) > MAX_DROP_SPOTS) {
                step++;
            }
            List<Vec3> spots = new ArrayList<>();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int dx = 0; dx < sx; dx += step) {
                for (int dz = 0; dz < sz; dz += step) {
                    for (int dy = 0; dy < sy; dy++) {
                        pos.set(minX + dx, minY + dy, minZ + dz);
                        if (!node.selection().contains(pos) || pos.equals(hubPos())) {
                            continue;
                        }
                        if (level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty()) {
                            spots.add(new Vec3(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5));
                            break;
                        }
                    }
                }
            }
            return spots;
        });
    }

    /** Where the next even spread starts, moved on by the given number of spots. */
    int dropCursor(Node node, int advance) {
        int size = Math.max(1, dropSpots(node).size());
        int start = dropCursors.getOrDefault(node.id(), 0) % size;
        dropCursors.put(node.id(), (start + advance) % size);
        return start;
    }

    void drop(Vec3 at, ItemStack stack) {
        ItemEntity item = new ItemEntity(level(), at.x, at.y, at.z, stack, 0, 0, 0);
        item.setDefaultPickUpDelay();
        item.getPersistentData().putLong(DROPPED, level().getGameTime());
        level().addFreshEntity(item);
    }

    /** So that what one place drops is not picked up again right away by another that collects. */
    boolean droppedRecently(ItemEntity item) {
        return item.getPersistentData().contains(DROPPED) && level().getGameTime() - item.getPersistentData().getLong(DROPPED) < 40;
    }
}

package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;

import java.util.*;

/** What the client knows about Doctor Strange's magic: portals, stopped time and bands. */
public final class Magic {
    private static final float[] OPENING = {0.12f, 0.45f, 0.75f, 1.05f, 1.35f};

    /** One block of the far side, ready to draw: its place from the portal and its faces. */
    static final class Cell {
        float x, y, z;
        final List<BakedQuad> quads = new ArrayList<>();
        final List<float[]> colours = new ArrayList<>();
        int fluid; // 0 none, 1 water, 2 lava
    }

    static final class Gate {
        Vec3 at;
        Direction facing;
        int stage, until, born;
        float radius, radiusOld;
        final List<Cell> view = new ArrayList<>();

        float radius(float partial) {
            return radiusOld + (radius - radiusOld) * partial;
        }
    }

    static final class Stop {
        Vec3 at;
        final Set<Integer> entities = new HashSet<>();
        int start, until;
    }

    static final class Bound {
        int target, start, until;
    }

    static final Map<UUID, Gate> GATES = new HashMap<>();
    static final Map<Integer, Stop> STOPS = new HashMap<>(); // by caster
    static final Map<Integer, Bound> BANDS = new HashMap<>(); // by caster

    static void clear() {
        GATES.clear();
        STOPS.clear();
        BANDS.clear();
    }

    static void tick() {
        for (Iterator<Gate> it = GATES.values().iterator(); it.hasNext(); ) {
            Gate gate = it.next();
            gate.radiusOld = gate.radius;
            float want = gate.stage < 0 ? 0 : OPENING[gate.stage];
            gate.radius += (want - gate.radius) * 0.3f;
            if (ClientData.ticks > gate.until) {
                if (gate.stage >= 0) { // ran out without being told: close
                    gate.stage = -1;
                    gate.until = ClientData.ticks + 10;
                } else it.remove();
            }
        }
        STOPS.values().removeIf(s -> ClientData.ticks > s.until);
        BANDS.values().removeIf(b -> ClientData.ticks > b.until);
    }

    static void portal(Network.PortalShape m) {
        var target = Minecraft.getInstance().getMainRenderTarget();
        if (!target.isStencilEnabled()) target.enableStencil(); // needed to cut the view into a circle
        Gate gate = GATES.get(m.owner());
        if (m.ticks() <= 0) {
            if (gate != null && gate.stage >= 0) {
                gate.stage = -1;
                gate.until = ClientData.ticks + 10;
            }
            return;
        }
        if (gate == null || gate.stage < 0 || m.stage() == 0) {
            gate = new Gate();
            gate.born = ClientData.ticks;
            GATES.put(m.owner(), gate);
        }
        gate.at = m.at();
        gate.facing = Direction.from2DDataValue(m.facing());
        gate.stage = Math.max(0, Math.min(4, m.stage()));
        gate.until = ClientData.ticks + m.ticks();
    }

    static void scene(Network.PortalScene m) {
        Gate gate = GATES.get(m.owner());
        Minecraft mc = Minecraft.getInstance();
        if (gate == null || mc.level == null || mc.player == null) return;
        gate.view.clear();
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        Set<Integer> solid = new HashSet<>();
        BlockState[] states = new BlockState[m.where().length];
        for (int i = 0; i < states.length; i++) {
            states[i] = Block.stateById(m.states()[i]);
            if (states[i].canOcclude() && Block.isShapeFullBlock(states[i].getOcclusionShape(mc.level, BlockPos.ZERO))) {
                solid.add(m.where()[i]);
            }
        }
        RandomSource random = RandomSource.create();
        BlockPos here = mc.player.blockPosition();
        for (int i = 0; i < states.length; i++) {
            BlockState state = states[i];
            int at = m.where()[i];
            Cell cell = new Cell();
            // measured from the portal: the far block you land on lines up with the floor on this side
            cell.x = (at >> 12 & 63) - 32 - 0.5f;
            cell.y = (at >> 6 & 63) - 32 - 1.2f;
            cell.z = (at & 63) - 32 - 0.5f;
            if (state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) cell.fluid = 2;
            else if (!state.getFluidState().isEmpty() && state.getRenderShape() != RenderShape.MODEL) cell.fluid = 1;
            if (state.getRenderShape() == RenderShape.MODEL && !state.is(Blocks.BARRIER)) {
                var model = blocks.getBlockModel(state);
                for (Direction face : new Direction[]{Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH,
                        Direction.WEST, Direction.EAST, null}) {
                    if (face != null && solid.contains(at + (face.getStepX() << 12) + (face.getStepY() << 6)
                            + face.getStepZ())) continue;
                    random.setSeed(42);
                    for (BakedQuad quad : model.getQuads(state, face, random, ModelData.EMPTY, null)) {
                        int rgb = quad.isTinted()
                                ? mc.getBlockColors().getColor(state, mc.level, here, quad.getTintIndex()) : 0xFFFFFF;
                        cell.quads.add(quad);
                        cell.colours.add(new float[]{(rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f});
                    }
                }
            }
            if (!cell.quads.isEmpty() || cell.fluid > 0) gate.view.add(cell);
        }
    }

    static void frozen(Network.Frozen m) {
        if (m.ticks() <= 0) {
            STOPS.remove(m.caster());
            return;
        }
        Stop stop = STOPS.computeIfAbsent(m.caster(), k -> {
            Stop s = new Stop();
            s.start = ClientData.ticks;
            return s;
        });
        stop.at = m.at();
        stop.until = ClientData.ticks + m.ticks() + 5;
        for (int id : m.entities()) stop.entities.add(id);
    }

    static void bands(Network.Bands m) {
        if (m.ticks() <= 0) {
            Bound old = BANDS.get(m.caster());
            if (old != null && old.target == m.target()) BANDS.remove(m.caster());
            return;
        }
        Bound bound = new Bound();
        bound.target = m.target();
        bound.start = ClientData.ticks;
        bound.until = ClientData.ticks + m.ticks() + 5;
        BANDS.put(m.caster(), bound);
    }

    static boolean frozen(Entity e) {
        for (Stop stop : STOPS.values()) if (stop.entities.contains(e.getId())) return true;
        return false;
    }

    static boolean stopping(Player caster) {
        return STOPS.containsKey(caster.getId());
    }

    /** A frozen creature's tick is skipped, so pin the things the renderer would otherwise blend between. */
    static void hold(LivingEntity e) {
        e.yBodyRotO = e.yBodyRot;
        e.yHeadRotO = e.yHeadRot;
        e.yRotO = e.getYRot();
        e.xRotO = e.getXRot();
        e.oAttackAnim = e.attackAnim;
        e.walkAnimation.update(0, 1);
        e.walkAnimation.update(0, 1);
        if (e.hurtTime > 0) e.hurtTime--;
    }
}

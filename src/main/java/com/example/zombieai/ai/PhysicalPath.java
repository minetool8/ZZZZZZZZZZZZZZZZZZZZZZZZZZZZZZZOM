package com.example.zombieai.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * A small A* that decides walkability from the REAL collision shapes (does the zombie's body fit here, is there
 * something to stand on), exactly like a player moving. It does not trust block "path types" or isPathfindable,
 * so modded / partial blocks (vertical slabs, furniture, decoration...) that vanilla pathfinding wrongly treats as
 * walls are handled correctly. Moves: 4 directions, step up 1, drop down up to 3.
 *
 * Used as a fallback when the vanilla pathfinder finds nothing, and to know whether digging is really needed.
 */
public final class PhysicalPath {
    private PhysicalPath() {}

    private static final int MAX_NODES = 3500;
    private static final int MAX_DROP = 3;

    private static long budgetTick = -1;
    private static int budgetUsed;

    /** At most 2 searches per game tick on the whole server, so many stuck zombies cannot lag it. */
    public static boolean tryBudget(long gameTime) {
        if (gameTime != budgetTick) {
            budgetTick = gameTime;
            budgetUsed = 0;
        }
        return ++budgetUsed <= 2;
    }

    private static final class Node {
        final BlockPos pos;
        final Node parent;
        final double g;
        final double f;
        Node(BlockPos pos, Node parent, double g, double f) {
            this.pos = pos;
            this.parent = parent;
            this.g = g;
            this.f = f;
        }
    }

    /**
     * path: waypoints (cell centres, feet height). Complete route when {@code exhausted} is false and path != null;
     * a best-effort partial route when the search hit its node limit (route unknown, NOT "no route").
     * exhausted && path == null: the whole reachable area was searched and the goal is really unreachable.
     */
    public static final class Result {
        public final List<Vec3> path;
        public final boolean noRoute;
        Result(List<Vec3> path, boolean noRoute) {
            this.path = path;
            this.noRoute = noRoute;
        }
    }

    /** Server-wide node budget per tick for the time-sliced floor searches (so many zombies cannot lag the tick). */
    private static final int NODES_PER_TICK = 1500;
    private static long nodeTick = -1;
    private static int nodesUsed;

    /** @return how many of {@code want} nodes this search may expand now (0 = the tick's budget is used up). */
    public static int takeNodes(long gameTime, int want) {
        if (gameTime != nodeTick) {
            nodeTick = gameTime;
            nodesUsed = 0;
        }
        int grant = Math.max(0, Math.min(want, NODES_PER_TICK - nodesUsed));
        nodesUsed += grant;
        return grant;
    }

    /** Runs a whole search at once (small budget: used where the answer is needed right now). */
    public static Result find(Mob mob, Vec3 goal) {
        Search search = new Search(mob, goal, MAX_NODES);
        while (!search.step(100_000)) {
            // step() finishes within its budget
        }
        return search.result();
    }

    /**
     * The same A*, but it can be run a few hundred nodes per tick ({@link #step}), so a long search for a route to
     * another floor never stalls the server.
     */
    public static final class Search {
        private final Level level;
        private final Mob mob;
        private final Vec3 goal;
        private final double w;
        private final double h;
        private final BlockPos start;
        private final int range;
        private final int maxNodes;
        private final PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        private final Map<Long, Double> bestG = new HashMap<>();
        private int expanded;
        private Node bestNode;
        private double bestH = Double.MAX_VALUE;
        private Result result;

        public Search(Mob mob, Vec3 goal, int maxNodes) {
            this.level = mob.level();
            this.mob = mob;
            this.goal = goal;
            this.w = Math.min(mob.getBbWidth(), 0.9);
            this.h = mob.getBbHeight();
            this.start = mob.blockPosition();
            this.range = (int) Math.min(48, Math.max(8, Math.sqrt(start.distToCenterSqr(goal.x, goal.y, goal.z)) + 8));
            this.maxNodes = maxNodes;
            open.add(new Node(start, null, 0.0, heuristic(start, goal)));
            bestG.put(start.asLong(), 0.0);
        }

        public Result result() { return result; }

        /** Expands up to {@code budget} nodes. @return true when the search is finished ({@link #result()} is set). */
        public boolean step(int budget) {
            if (result != null) return true;
            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            int done = 0;
            while (!open.isEmpty() && expanded < maxNodes) {
                if (done++ >= budget) return false;
                expanded++;
                Node cur = open.poll();
                Double known = bestG.get(cur.pos.asLong());
                if (known != null && cur.g > known) continue;
                double gx = cur.pos.getX() + 0.5 - goal.x;
                double gz = cur.pos.getZ() + 0.5 - goal.z;
                if (gx * gx + gz * gz <= 1.6 * 1.6 && Math.abs(cur.pos.getY() - goal.y) <= 1.6) {
                    result = new Result(build(cur), false);
                    return true;
                }
                double hh = heuristic(cur.pos, goal);
                if (hh < bestH) {
                    bestH = hh;
                    bestNode = cur;
                }
                for (int[] d : dirs) {
                    int nx = cur.pos.getX() + d[0];
                    int nz = cur.pos.getZ() + d[1];
                    if (Math.abs(nx - start.getX()) > range || Math.abs(nz - start.getZ()) > range) continue;
                    double mx = cur.pos.getX() + 0.5 + d[0] * 0.5;
                    double mz = cur.pos.getZ() + 0.5 + d[1] * 0.5;
                    int cy = cur.pos.getY();

                    // same level
                    if (fits(level, mob, mx, cy, mz, w, h)) {
                        BlockPos dest = new BlockPos(nx, cy, nz);
                        if (canStand(level, mob, dest, w, h)) {
                            push(open, bestG, cur, dest, goal, 1.0);
                        }
                    }
                    // step up one block
                    if (fits(level, mob, cur.pos.getX() + 0.5, cy + 1, cur.pos.getZ() + 0.5, w, h)
                            && fits(level, mob, mx, cy + 1, mz, w, h)) {
                        BlockPos dest = new BlockPos(nx, cy + 1, nz);
                        if (canStand(level, mob, dest, w, h)) {
                            push(open, bestG, cur, dest, goal, 1.6);
                        }
                    }
                    // drop down 1..3 blocks
                    if (fits(level, mob, mx, cy, mz, w, h)) {
                        for (int drop = 1; drop <= MAX_DROP; drop++) {
                            if (!fits(level, mob, nx + 0.5, cy - drop + 1, nz + 0.5, w, h)) break;
                            BlockPos dest = new BlockPos(nx, cy - drop, nz);
                            if (canStand(level, mob, dest, w, h)) {
                                push(open, bestG, cur, dest, goal, 1.0 + drop * 0.5);
                                break;
                            }
                        }
                    }
                }
            }
            if (open.isEmpty()) {
                result = new Result(null, true);   // everything reachable was searched: really no route
                return true;
            }
            // Node limit hit: route unknown. Hand back the closest point reached so the zombie keeps making progress.
            List<Vec3> partial = bestNode != null ? build(bestNode) : null;
            result = new Result(partial != null && !partial.isEmpty() ? partial : null, false);
            return true;
        }
    }

    private static void push(PriorityQueue<Node> open, Map<Long, Double> bestG, Node cur, BlockPos dest,
                             Vec3 goal, double cost) {
        double g = cur.g + cost;
        Double old = bestG.get(dest.asLong());
        if (old != null && old <= g) return;
        bestG.put(dest.asLong(), g);
        open.add(new Node(dest, cur, g, g + heuristic(dest, goal)));
    }

    private static double heuristic(BlockPos p, Vec3 goal) {
        double flat = Math.abs(p.getX() + 0.5 - goal.x) + Math.abs(p.getZ() + 0.5 - goal.z);
        double climb = Math.max(0.0, goal.y - p.getY()) * 1.6;   // every block up costs at least 1.6
        return Math.max(flat, climb);
    }

    private static List<Vec3> build(Node end) {
        List<Vec3> out = new ArrayList<>();
        for (Node n = end; n != null && n.parent != null; n = n.parent) {
            out.add(new Vec3(n.pos.getX() + 0.5, n.pos.getY(), n.pos.getZ() + 0.5));
        }
        Collections.reverse(out);
        return out;
    }

    /** Does the body fit (no block collision) at this exact spot? */
    private static boolean fits(Level level, Mob mob, double cx, double y, double cz, double w, double h) {
        AABB box = new AABB(cx - w / 2, y, cz - w / 2, cx + w / 2, y + h, cz + w / 2);
        BlockPos probe = BlockPos.containing(cx, y, cz);
        if (!level.hasChunkAt(probe)) return false;
        return level.noCollision(mob, box);
    }

    private static boolean canStand(Level level, Mob mob, BlockPos pos, double w, double h) {
        if (!fits(level, mob, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, w, h)) return false;
        BlockPos below = pos.below();
        BlockState bs = level.getBlockState(below);
        if (bs.getCollisionShape(level, below).isEmpty()) return false;   // nothing to stand on
        return !hazard(level, pos) && !hazard(level, below);
    }

    private static boolean hazard(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return level.getFluidState(pos).is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || s.is(Blocks.CACTUS)
                || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.WITHER_ROSE);
    }
}

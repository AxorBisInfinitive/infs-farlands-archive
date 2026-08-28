package com.inf.farlands.terrain.blockMaze;

import com.inf.farlands.util.HashUtil;
import com.inf.farlands.util.WorldBounds;
import com.inf.farlands.terrain.BlockSystem;
import com.inf.farlands.terrain.noiseBeta1_7_3.LegacyPerlinNoise;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.PriorityQueue;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

/**
 * 3D 确定性单元迷宫逐块几何系统（V2 重做）。
 *
 * <p>几何：通道内部 4×4×4（rx/ry/rz ∈ [0,3]），隔断墙 2 块厚（rx/ry/rz ∈ [4,5]），
 * 周期 6（XZ 与 Y 相同）。单元 = 16³ 格 = 96 块边长。
 *
 * <p>迷宫算法：
 *  - 单元内：Prim 随机生成树（6 邻域，确定性随机流），树后注入环：
 *    优先目标 = 垂直死路格（度 1 且唯一边垂直）——补一条水平环边，
 *    消灭"井顶堵死"坏形态（垂直死路转环，井顶必有水平出口）；
 *    剩余环预算 CYCLES_PER_UNIT 随机注入。
 *  - 跨单元：确定性父树门——每个单元的父 = 字典序更小邻居中 hash 最小者
 *    （无环、全局连通到角落根单元），父单元之间必打通一扇门；
 *    随机门按概率补跨单元环。
 *
 * <p>装饰：
 *  - 材质：LegacyPerlinNoise 低频分区（黑曜石/哭泣黑曜石）。
 *  - 灯：确定性哈希 LAMP_DEN 海晶灯，嵌 ry=4 隔断层、通道投影内、
 *    垂直井口列禁灯（防穿墙光泄 + 挡井口）。
 *  - 藤蔓：攀爬辅助。每个垂直井 1 条垂链：方向 = 井顶格出口方向
 *    （多出口固定优先级 N→W→E→S），垂链贴出口侧边列（玩家进井/出井
 *    方向一致，转弯无忧）；面集合 = 井顶格墙方向 ∪ {出口方向}（出口
 *    方向面自"上方第一个 D 墙层"起向下传播，靠上方同向藤蔓支撑——
 *    VineBlock.canSupportAtFace 水平兜底分支）；井筒层（Y 隔断）同链
 *    延续，玩家可全高攀爬。
 *
 * <p>确定性：单元种子 = hashPos(seed ^ ux, uy, uz)，与种子相关；
 * 全部几何/算法/装饰参数为常量（非 Config）。
 *
 * <p>流体：空气 fluidPicker + 空气 aquifer（迷宫不生成水）。
 */
@SuppressWarnings("null")
public final class MazeBlockSystem implements BlockSystem {

    // ---- 几何常量 ----

    private static final int CELL_XZ = 4; // 通道内部宽度（块）
    private static final int CELL_Y = 4; // 通道内部高度（块）
    private static final int WALL = 2; // 隔断墙厚（块）
    private static final int PERIOD_XZ = CELL_XZ + WALL; // 6
    private static final int PERIOD_Y = CELL_Y + WALL; // 6
    private static final int UNIT = 16; // 单元边长（格）
    private static final int UNIT_MASK = UNIT - 1;
    private static final int UNIT_BITS = 4; // log2(UNIT)
    private static final int UNIT_CELLS = UNIT * UNIT * UNIT; // 4096

    private static final int MIN_B = WorldBounds.MIN_PLAYABLE_BLOCK; // -2147483632
    private static final int MAX_B = WorldBounds.MAX_PLAYABLE_BLOCK; // 2147483631
    private static final int SHELL = 2; // 外壳厚度（块），最外层 SHELL 块全墙

    private static final double MAT_FREQ = 1.0 / 32.0; // 材质噪声低频
    private static final long MAT_SALT = 0x9E3779B97F4A7C15L;

    // ---- 迷宫参数（常量，非 Config）----

    /** 单元内额外环数（垂直死路补环之外的随机环预算）。 */
    private static final int CYCLES_PER_UNIT = 4;
    /** 跨单元随机门概率（每单元面对 ~0.5 条期望）。 */
    private static final double DOOR_CHANCE = 0.083;

    // ---- 灯 ----

    /** 灯密度：每格 1/LAMP_DEN 概率，确定性哈希。 */
    private static final int LAMP_DEN = 12;

    // ---- 方向（藤蔓用）：0=N, 1=W, 2=E, 3=S ----

    private static final int[] DIR_DX = { 0, -1, 1, 0 };
    private static final int[] DIR_DZ = { -1, 0, 0, 1 };
    /** 固定优先级：N→W→E→S。 */
    private static final int[] DIR_PRIORITY = { 0, 1, 2, 3 };

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState OBSIDIAN = Blocks.OBSIDIAN.defaultBlockState();
    private static final BlockState CRYING_OBSIDIAN = Blocks.CRYING_OBSIDIAN.defaultBlockState();
    private static final BlockState SEA_LANTERN = Blocks.SEA_LANTERN.defaultBlockState();

    // ---- 单元数据 ----

    /** 一个单元 16³ 格的迷宫数据：有效格 + 三方向隔断（true = 墙，树边/门/环 = false）。 */
    private static final class MazeUnit {
        final boolean[] valid = new boolean[UNIT_CELLS];
        final boolean[] wallX = new boolean[UNIT_CELLS]; // 格 +X 隔断
        final boolean[] wallY = new boolean[UNIT_CELLS]; // 格 +Y 隔断
        final boolean[] wallZ = new boolean[UNIT_CELLS]; // 格 +Z 隔断

        {
            Arrays.fill(wallX, true);
            Arrays.fill(wallY, true);
            Arrays.fill(wallZ, true);
        }
    }

    private static final class UnitState {
        int ux = Integer.MIN_VALUE;
        int uy;
        int uz;
        MazeUnit unit;
    }

    /** fillBlock 多线程（genPool）逐格调用，ThreadLocal 缓存当前单元，命中 O(1)。 */
    private static final ThreadLocal<UnitState> TL = ThreadLocal.withInitial(UnitState::new);

    private static int idx(int lx, int ly, int lz) {
        return (lx << (UNIT_BITS * 2)) | (ly << UNIT_BITS) | lz;
    }

    // ---- 状态 ----

    private long worldSeed;
    private volatile LegacyPerlinNoise matNoise;

    // ---- BlockSystem ----

    @Override
    public Aquifer.FluidPicker createFluidPicker(NoiseGeneratorSettings settings) {
        // 空气 picker：恒 AIR，防低 Y 迷宫通道被水淹没
        return (x, y, z) -> new Aquifer.FluidStatus(Integer.MIN_VALUE, Blocks.AIR.defaultBlockState());
    }

    @Override
    public void onLevelLoad(long seed) {
        this.worldSeed = seed;
        this.matNoise = null; // 种子变化 → 材质噪声重建（懒）
    }

    // ---- fillBlock：逐格判定 ----

    @Override
    public BlockState fillBlock(int x, int y, int z) {
        // R1 腔：最高优先（入口/出口 + 入口连接带，壳内开口）
        if (inEntrance(x, y, z) || inExit(x, y, z) || inEntranceConnector(x, y, z)) {
            return AIR;
        }
        int gx = Math.floorDiv(x, PERIOD_XZ);
        int gy = Math.floorDiv(y, PERIOD_Y);
        int gz = Math.floorDiv(z, PERIOD_XZ);
        int rx = Math.floorMod(x, PERIOD_XZ);
        int ry = Math.floorMod(y, PERIOD_Y);
        int rz = Math.floorMod(z, PERIOD_XZ);

        // R2 格部分超界 → 墙（该格界内块全墙）
        if (!fullyInWorld(gx, gy, gz)) {
            return wall(x, y, z);
        }
        // R3 壳：最外层 SHELL 块全墙（封口，仅两口在 R1 开）
        if (x <= MIN_B + SHELL - 1 || x >= MAX_B - SHELL + 1
                || y <= MIN_B + SHELL - 1 || y >= MAX_B - SHELL + 1
                || z <= MIN_B + SHELL - 1 || z >= MAX_B - SHELL + 1) {
            return wall(x, y, z);
        }
        int ux = Math.floorDiv(gx, UNIT);
        int uy = Math.floorDiv(gy, UNIT);
        int uz = Math.floorDiv(gz, UNIT);
        MazeUnit u = getUnit(ux, uy, uz);
        int lx = gx & UNIT_MASK; // floorMod(gx, 16)（gx 负时 &15 = floorMod ✓）
        int ly = gy & UNIT_MASK;
        int lz = gz & UNIT_MASK;
        int id = idx(lx, ly, lz);

        // R4 隔断层（格间 2 块厚）：树边/门/环打通 → 通道截面全开，否则墙
        // X 隔断（rx == 4,5）：截面 = ry<=3 && rz<=3
        if (rx == PERIOD_XZ - 1 || rx == PERIOD_XZ - 2) {
            if (ry <= CELL_Y - 1 && rz <= CELL_XZ - 1) {
                return isOpen(gx, gy, gz, 1, 0, 0) ? AIR : wall(x, y, z);
            }
            return wall(x, y, z); // 角块
        }
        // Z 隔断（rz == 4,5）：截面 = rx<=3 && ry<=3
        if (rz == PERIOD_XZ - 1 || rz == PERIOD_XZ - 2) {
            if (rx <= CELL_XZ - 1 && ry <= CELL_Y - 1) {
                return isOpen(gx, gy, gz, 0, 0, 1) ? AIR : wall(x, y, z);
            }
            return wall(x, y, z);
        }
        // Y 隔断（ry == 4,5）：截面 = rx<=3 && rz<=3
        if (ry == PERIOD_Y - 1 || ry == PERIOD_Y - 2) {
            if (rx <= CELL_XZ - 1 && rz <= CELL_XZ - 1) {
                if (isOpen(gx, gy, gz, 0, 1, 0)) {
                    // 垂直井口：井筒。垂链延续到井筒层（同贴边列同面），
                    // 否则 2 块井筒无法跳跃跨越，玩家爬不上去。
                    BlockState vine = vineInShaft(gx, gy, gz, ry, rx, rz);
                    if (vine != null) {
                        return vine;
                    }
                    return AIR;
                }
                // 灯：嵌 ry=4 隔断层（紧贴通道顶），随机哈希，通道投影内。
                // ry=5 是井筒/墙的第二层，灯只嵌下层（光向下直照通道）。
                if (ry == PERIOD_Y - 2 && (HashUtil.hashPos(x, y, z) & 0x7FFFFFFF) % LAMP_DEN == 0) {
                    return SEA_LANTERN;
                }
                return wall(x, y, z);
            }
            return wall(x, y, z);
        }

        // R5 通道空间（rx,ry,rz ∈ [0,3]）
        if (!u.valid[id]) {
            return wall(x, y, z); // 无效格（非树节点）
        }
        // 藤蔓：垂直井口格（上下至少一打通），整井 1 条垂链，贴出口侧边列
        if (isOpen(gx, gy, gz, 0, 1, 0) || isOpen(gx, gy, gz, 0, -1, 0)) {
            BlockState vine = vineAt(gx, gy, gz, ry, rx, rz);
            if (vine != null) {
                return vine;
            }
        }
        return AIR;
    }

    // ---- 藤蔓：整井 1 条垂链，方向 = 井顶出口方向 ----

    /**
     * 垂直井信息：井顶格（isOpen(0,1,0)=false 的最上层）、井顶格墙方向面集合
     * S、出口方向 D（开口方向固定优先级 N→W→E→S）。同一垂直井内所有格
     * 共享同一 S/D（自任何格向上扫描到同一井顶）。
     * 静态类 + ThreadLocal 复用：fillBlock 热路径，每井口格一次 scanWell，
     * 避免每次 new 对象。
     */
    private static final class WellInfo {
        int top; // 井顶格 gy
        int faces; // 链顶面集合 = 井顶格墙方向（bit0=N bit1=W bit2=E bit3=S）
        int d; // 出口方向（-1 = 井顶无开口，不应发生：垂直死路补环已消灭）
    }

    private static final ThreadLocal<WellInfo> WELL_INFO = ThreadLocal.withInitial(WellInfo::new);

    /** 自格 (gx,gy,gz) 向上扫描井顶并计算 S/D。返回 null = 该格上方不是井口（防御）。 */
    private WellInfo scanWell(int gx, int gy, int gz) {
        // 井顶 = 沿 +Y 连续"上方打通"的最后一个格
        int top = gy;
        while (isOpen(gx, top, gz, 0, 1, 0)) {
            top++;
        }
        int walls = 0;
        int opens = 0;
        for (int d = 0; d < 4; d++) {
            if (isOpen(gx, top, gz, DIR_DX[d], 0, DIR_DZ[d])) {
                opens |= 1 << d;
            } else {
                walls |= 1 << d;
            }
        }
        WellInfo w = WELL_INFO.get();
        w.top = top;
        w.faces = walls;
        w.d = -1;
        for (int p : DIR_PRIORITY) {
            if ((opens & (1 << p)) != 0) {
                w.d = p;
                break;
            }
        }
        return w;
    }

    /**
     * 藤蔓：整井 1 条垂链，方向 = 井顶格出口方向 D（固定优先级 N→W→E→S）。
     *
     * <p>链顶锚：
     *  - 井顶格通道层有墙（faces != 0）→ 链顶 = 井顶格（贴壁锚 + D 面自上方
     *    第一个 D 墙层向下传播）。
     *  - 井顶格通道层四面全开（十字路口，faces == 0）→ 链顶降一层：锚在
     *    top-1 的井筒层（ry=4,5 的通道投影块 4 面全是 X/Z 隔断角块 = 墙，可贴壁）。
     *    井顶格自身通道层（gy == top）不挂藤蔓——玩家爬链到井筒顶后直接
     *    进入十字路口通道（井筒顶 = 井顶格通道底，无隔断）。面集合 = {D}
     *    （D 面自井筒层贴壁锚向下传播，整链同面）。
     *
     * @param ry 当前块在格内的 Y 位置（0..3 = 通道层；4,5 = Y 隔断/井筒层）
     */
    private BlockState vineAt(int gx, int gy, int gz, int ry, int rx, int rz) {
        WellInfo w = scanWell(gx, gy, gz);
        int d = w.d;
        if (d == -1) {
            return null; // 井顶无开口（防御；正常被垂直死路补环消灭）
        }
        int faces;
        if (w.faces == 0) {
            // 十字路口井顶：链顶降层到 top-1 井筒层；井顶格通道层自身不挂
            if (gy >= w.top) {
                return null;
            }
            faces = 1 << d;
        } else {
            faces = w.faces;
            if (hasDWallBelowTop(gx, gy, gz, w, d)) {
                faces |= 1 << d;
            }
        }
        // 贴边列：本格 (rx,rz) 必须在出口方向的通道边列
        if (!onEdgeColumn(d, rx, rz)) {
            return null;
        }
        return vineState(faces);
    }

    /** 井筒层（Y 隔断）藤蔓：与下方通道层同一垂链，贴边列 + 同面集合。 */
    private BlockState vineInShaft(int gx, int gy, int gz, int ry, int rx, int rz) {
        // 井筒属于格 gy 的顶部（ry=4,5），垂链状态同 gy 通道层
        return vineAt(gx, gy, gz, ry, rx, rz);
    }

    /** 本格 (rx,rz) 是否位于出口方向 d 的通道边列（贴壁侧）。 */
    private static boolean onEdgeColumn(int d, int rx, int rz) {
        switch (d) {
            case 0: // N：rz == 0（-Z 侧）
                return rz == 0;
            case 1: // W：rx == 0（-X 侧）
                return rx == 0;
            case 2: // E：rx == CELL_XZ - 1（+X 侧）
                return rx == CELL_XZ - 1;
            default: // S：rz == CELL_XZ - 1（+Z 侧）
                return rz == CELL_XZ - 1;
        }
    }

    /** 上方（含本格向上）是否存在 D 墙层——存在则 D 面自该层向下传播到本格。 */
    private boolean hasDWallBelowTop(int gx, int gy, int gz, WellInfo w, int d) {
        for (int k = w.top - 1; k >= gy; k--) {
            if (!isOpen(gx, k, gz, DIR_DX[d], 0, DIR_DZ[d])) {
                return true;
            }
        }
        return false;
    }

    /** 按面集合构造藤蔓状态（1-4 个面）。faces == 0 返回 null。 */
    private static BlockState vineState(int faces) {
        if (faces == 0) {
            return null;
        }
        BlockState s = Blocks.VINE.defaultBlockState();
        if ((faces & 1) != 0) {
            s = s.setValue(VineBlock.NORTH, true);
        }
        if ((faces & 2) != 0) {
            s = s.setValue(VineBlock.WEST, true);
        }
        if ((faces & 4) != 0) {
            s = s.setValue(VineBlock.EAST, true);
        }
        if ((faces & 8) != 0) {
            s = s.setValue(VineBlock.SOUTH, true);
        }
        return s;
    }

    // ---- 壳/腔 ----

    /**
     * 入口腔：x∈[MIN,MIN+2], y∈[MIN+1,MIN+3], z∈[MIN,MIN+2]（壳内角落开口）。
     * 入口腔位于超界格内（MIN 角），迷宫有效区从 MIN_B+4 起——需连接带
     * {@link #inEntranceConnector} 把腔对角接到有效格 (MIN+4, MIN+4, MIN+4) 通道。
     */
    private static boolean inEntrance(int x, int y, int z) {
        return x >= MIN_B && x <= MIN_B + 2
                && y >= MIN_B + 1 && y <= MIN_B + 3
                && z >= MIN_B && z <= MIN_B + 2;
    }

    /**
     * 入口连接带：x,y,z ∈ [MIN_B+2, MIN_B+4]（3³ 块）——从入口腔的 +X/+Y/+Z
     * 上角 (MIN+2,MIN+2,MIN+2) 到有效格起点 (MIN+4,MIN+4,MIN+4) 的对角通道，
     * 玩家从腔经连接带进入迷宫。连接带覆盖有效格 rx=ry=rz=0 的 1 块角（强制 AIR）。
     */
    private static boolean inEntranceConnector(int x, int y, int z) {
        return x >= MIN_B + 2 && x <= MIN_B + 4
                && y >= MIN_B + 2 && y <= MIN_B + 4
                && z >= MIN_B + 2 && z <= MIN_B + 4;
    }

    /**
     * 出口腔：x,y,z ∈ [MAX_B-9, MAX_B]（10³ 块）——覆盖迷宫最顶层最东格
     * （gx=gy=gz=357913937，通道块 [MAX-9, MAX-6]）+ 向世界边界延伸的
     * 超界带 [MAX-5, MAX]。玩家从迷宫最东上角通道走进腔 → +X/+Y/+Z 出世界。
     * （V2 周期 6 下有效格通道末端 = MAX-6，腔必须从 MAX-9 起才咬住迷宫。）
     */
    private static boolean inExit(int x, int y, int z) {
        return x >= MAX_B - 9 && x <= MAX_B
                && y >= MAX_B - 9 && y <= MAX_B
                && z >= MAX_B - 9 && z <= MAX_B;
    }

    /** 格是否完全在可玩范围（块范围 [g*period, g*period+cell-1] 全在界）。WorldBounds 常量，防配置漂移。 */
    private static boolean fullyInWorld(int gx, int gy, int gz) {
        return (long) gx * PERIOD_XZ >= MIN_B && (long) gx * PERIOD_XZ + CELL_XZ <= MAX_B
                && (long) gy * PERIOD_Y >= MIN_B && (long) gy * PERIOD_Y + CELL_Y <= MAX_B
                && (long) gz * PERIOD_XZ >= MIN_B && (long) gz * PERIOD_XZ + CELL_XZ <= MAX_B;
    }

    // ---- 单元生成 ----

    private MazeUnit getUnit(int ux, int uy, int uz) {
        UnitState s = TL.get();
        if (s.ux != ux || s.uy != uy || s.uz != uz) {
            s.ux = ux;
            s.uy = uy;
            s.uz = uz;
            s.unit = generateUnit(ux, uy, uz);
        }
        return s.unit;
    }

    /** 单元存在性（数学判定，O(1)）：该单元格范围内是否存在完全在界的格。 */
    private static boolean unitExists(int ux, int uy, int uz) {
        return unitAxisExists(ux) && unitAxisExists(uy) && unitAxisExists(uz);
    }

    /** 单轴：单元 [16u, 16u+15] 内是否存在格 g 使 g*period+cell-1 完全在 [MIN_B, MAX_B]。 */
    private static boolean unitAxisExists(int u) {
        // 格 g 在界内：g*P >= MIN_B && g*P + C <= MAX_B
        // → g >= ceil(MIN_B / P) && g <= floor((MAX_B - C) / P)
        long gMin = Math.max((long) u * UNIT, ceilDiv(MIN_B, PERIOD_XZ));
        long gMax = Math.min((long) u * UNIT + UNIT - 1, Math.floorDiv((long) MAX_B - CELL_XZ, PERIOD_XZ));
        return gMin <= gMax;
    }

    private static long ceilDiv(long a, long b) {
        return Math.floorDiv(a + b - 1, b);
    }

    /** 确定性生成一个单元：Prim 随机生成树 + 垂直死路补环 + 额外环。 */
    private MazeUnit generateUnit(int ux, int uy, int uz) {
        long seed = HashUtil.hashPos(worldSeed ^ ux, uy, uz);
        RandomSource rand = RandomSource.create(seed);
        MazeUnit u = new MazeUnit();
        // 有效格（完全在界）
        for (int lx = 0; lx < UNIT; lx++) {
            int gx = ux * UNIT + lx;
            for (int ly = 0; ly < UNIT; ly++) {
                int gy = uy * UNIT + ly;
                for (int lz = 0; lz < UNIT; lz++) {
                    int gz = uz * UNIT + lz;
                    u.valid[idx(lx, ly, lz)] = fullyInWorld(gx, gy, gz);
                }
            }
        }
        // Prim：从第一个有效格起，6 邻域，边权重 = 确定性随机流
        int start = -1;
        for (int i = 0; i < UNIT_CELLS; i++) {
            if (u.valid[i]) {
                start = i;
                break;
            }
        }
        if (start == -1) {
            return u; // 全无效（理论不可能：单元必与界内相交）
        }
        int[] best = new int[UNIT_CELLS];
        int[] bestFrom = new int[UNIT_CELLS];
        boolean[] done = new boolean[UNIT_CELLS];
        Arrays.fill(best, Integer.MAX_VALUE);
        Arrays.fill(bestFrom, -1);
        done[start] = true;
        PriorityQueue<long[]> pq = new PriorityQueue<>(Comparator.comparingLong(a -> a[0]));
        relaxNeighbors(u, rand, best, bestFrom, done, pq, start);
        while (!pq.isEmpty()) {
            long[] e = pq.poll();
            int v = (int) e[1];
            if (done[v]) {
                continue;
            }
            if (best[v] > e[0]) {
                continue; // 惰性删除：过期的低优先级条目
            }
            done[v] = true;
            breakWall(u, bestFrom[v], v);
            relaxNeighbors(u, rand, best, bestFrom, done, pq, v);
        }
        // 环注入：
        // 1) 垂直死路补环：度 1 且唯一边垂直的格 → 补一条水平环边，
        //    消灭"井顶堵死"坏形态（垂直死路转环，井顶必有水平出口）。
        // 2) 额外环：CYCLES_PER_UNIT 条，从未打通的墙中随机选。
        for (int i = 0; i < UNIT_CELLS; i++) {
            if (!u.valid[i]) {
                continue;
            }
            int edges = 0;
            boolean hasV = false;
            boolean hasH = false;
            if (!u.wallX[i]) { edges++; hasH = true; }
            if (!u.wallZ[i]) { edges++; hasH = true; }
            if (!u.wallY[i]) { edges++; hasV = true; }
            if (edges == 1 && hasV && !hasH) {
                // 补一条水平环边：固定优先级 +Z → +X（确定性）
                if (u.wallZ[i]) {
                    u.wallZ[i] = false;
                } else {
                    u.wallX[i] = false; // 防御：hasH=false 时 wallZ/wallX 必 true
                }
            }
        }
        // 额外环：随机选 CYCLES_PER_UNIT 条未打通的墙（含 wallY，垂直环也可）
        int budget = CYCLES_PER_UNIT;
        int guard = 0;
        while (budget > 0 && guard++ < UNIT_CELLS * 8) {
            int i = rand.nextInt(UNIT_CELLS);
            if (!u.valid[i]) {
                continue;
            }
            int axis = rand.nextInt(3);
            boolean broke = false;
            if (axis == 0 && u.wallX[i]) {
                u.wallX[i] = false;
                broke = true;
            } else if (axis == 1 && u.wallY[i]) {
                u.wallY[i] = false;
                broke = true;
            } else if (axis == 2 && u.wallZ[i]) {
                u.wallZ[i] = false;
                broke = true;
            }
            if (broke) {
                budget--;
            }
        }
        return u;
    }

    /** Prim 松弛：把 v 的未完成邻居加入优先队列（边权 = 确定性随机流）。 */
    private static void relaxNeighbors(MazeUnit u, RandomSource rand,
            int[] best, int[] bestFrom, boolean[] done, PriorityQueue<long[]> pq, int v) {
        int lx = v >>> (UNIT_BITS * 2), ly = (v >>> UNIT_BITS) & UNIT_MASK, lz = v & UNIT_MASK;
        int[][] dirs = {
                { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 }, { 0, 0, -1 }
        };
        for (int[] d : dirs) {
            int nl = v + d[0] * (UNIT * UNIT) + d[1] * UNIT + d[2];
            if (d[0] == 1 && lx == UNIT - 1) continue;
            if (d[0] == -1 && lx == 0) continue;
            if (d[1] == 1 && ly == UNIT - 1) continue;
            if (d[1] == -1 && ly == 0) continue;
            if (d[2] == 1 && lz == UNIT - 1) continue;
            if (d[2] == -1 && lz == 0) continue;
            if (!u.valid[nl] || done[nl]) {
                continue;
            }
            int w = rand.nextInt(); // 确定性边权
            if (w < best[nl]) {
                best[nl] = w;
                bestFrom[nl] = v;
                pq.add(new long[] { w, nl });
            }
        }
    }

    /** Prim 树边打通：v 与其父 f 之间对应隔断 false。 */
    private static void breakWall(MazeUnit u, int from, int v) {
        int flx = from >>> (UNIT_BITS * 2), fly = (from >>> UNIT_BITS) & UNIT_MASK, flz = from & UNIT_MASK;
        int vlx = v >>> (UNIT_BITS * 2), vly = (v >>> UNIT_BITS) & UNIT_MASK, vlz = v & UNIT_MASK;
        if (vlx == flx + 1) {
            u.wallX[from] = false;
        } else if (vlx == flx - 1) {
            u.wallX[v] = false;
        } else if (vly == fly + 1) {
            u.wallY[from] = false;
        } else if (vly == fly - 1) {
            u.wallY[v] = false;
        } else if (vlz == flz + 1) {
            u.wallZ[from] = false;
        } else {
            u.wallZ[v] = false;
        }
    }

    // ---- 隔断判定 ----

    /**
     * 格 (gx,gy,gz) 与 (gx+dx,gy+dy,gz+dz) 之间的隔断是否打通。
     * 同单元 → 树边/环（wall 数组）；跨单元 → 父树门/随机门（确定性函数）。
     */
    private boolean isOpen(int gx, int gy, int gz, int dx, int dy, int dz) {
        if (!fullyInWorld(gx, gy, gz)) {
            return false;
        }
        int nx = gx + dx, ny = gy + dy, nz = gz + dz;
        if (!fullyInWorld(nx, ny, nz)) {
            return false;
        }
        int uAx = Math.floorDiv(gx, UNIT), uAy = Math.floorDiv(gy, UNIT), uAz = Math.floorDiv(gz, UNIT);
        int uBx = Math.floorDiv(nx, UNIT), uBy = Math.floorDiv(ny, UNIT), uBz = Math.floorDiv(nz, UNIT);
        if (uAx == uBx && uAy == uBy && uAz == uBz) {
            MazeUnit u = getUnit(uAx, uAy, uAz);
            int lx = gx & UNIT_MASK, ly = gy & UNIT_MASK, lz = gz & UNIT_MASK;
            int id = idx(lx, ly, lz);
            if (dx == 1) return !u.wallX[id];
            if (dy == 1) return !u.wallY[id];
            if (dz == 1) return !u.wallZ[id];
            if (dx == -1) return !u.wallX[idx(lx - 1, ly, lz)];
            if (dy == -1) return !u.wallY[idx(lx, ly - 1, lz)];
            return !u.wallZ[idx(lx, ly, lz - 1)];
        }
        // 跨单元：父树门（父单元之间必打通）或随机门（概率补环），
        // 均为"1 个门格对"（该格对的 4×4 通道截面打通，其余边界格仍墙）
        return crossUnitOpen(uAx, uAy, uAz, uBx, uBy, uBz)
                && doorSelected(gx, gy, gz, dx, dy, dz, uAx, uAy, uAz, uBx, uBy, uBz);
    }

    /** 跨单元门：父树门（父单元之间必打通）或随机门（概率补环），确定性。 */
    private boolean crossUnitOpen(int ax, int ay, int az, int bx, int by, int bz) {
        if (isParentOf(bx, by, bz, ax, ay, az) || isParentOf(ax, ay, az, bx, by, bz)) {
            return true;
        }
        long a = HashUtil.hashPos(ax, ay, az);
        long b = HashUtil.hashPos(bx, by, bz);
        long lo = Math.min(a, b), hi = Math.max(a, b);
        long h = HashUtil.hashPos(worldSeed ^ lo, 0, hi);
        return (h & 0x7FFFFFFFFFFFFFFFL) / (double) Long.MAX_VALUE < DOOR_CHANCE;
    }

    /**
     * 门格对选择：跨单元有门时，接触面 16×16 格中确定性选 1 个格对
     * （该格对的通道截面打通，其余边界格仍墙）。轴由 dx/dy/dz 决定。
     */
    private boolean doorSelected(int gx, int gy, int gz, int dx, int dy, int dz,
            int uAx, int uAy, int uAz, int uBx, int uBy, int uBz) {
        long pair = HashUtil.hashPos(uAx, uAy, uAz) ^ HashUtil.hashPos(uBx, uBy, uBz);
        long h;
        if (dx != 0) {
            h = HashUtil.hashPos(worldSeed ^ pair, 1, 0); // X 门：选 (ly, lz)
            return (gy & UNIT_MASK) == ((int) (h >>> 32) & UNIT_MASK)
                    && (gz & UNIT_MASK) == ((int) h & UNIT_MASK);
        } else if (dy != 0) {
            h = HashUtil.hashPos(worldSeed ^ pair, 2, 0); // Y 门：选 (lx, lz)
            return (gx & UNIT_MASK) == ((int) (h >>> 32) & UNIT_MASK)
                    && (gz & UNIT_MASK) == ((int) h & UNIT_MASK);
        } else {
            h = HashUtil.hashPos(worldSeed ^ pair, 3, 0); // Z 门：选 (lx, ly)
            return (gx & UNIT_MASK) == ((int) (h >>> 32) & UNIT_MASK)
                    && (gy & UNIT_MASK) == ((int) h & UNIT_MASK);
        }
    }

    /** 单元 B 是否为单元 A 的父：B 是 A 的候选父（lexLess 邻居且存在）中 hash 最小者。 */
    private boolean isParentOf(int ax, int ay, int az, int bx, int by, int bz) {
        // 父必须字典序更小（无环树，递归到角落根单元）
        if (!lexLess(bx, by, bz, ax, ay, az)) {
            return false;
        }
        if (!isNeighbor(ax, ay, az, bx, by, bz)) {
            return false;
        }
        if (!unitExists(bx, by, bz)) {
            return false;
        }
        long bHash = HashUtil.hashPos(worldSeed ^ bx, by, bz);
        // 遍历 A 的所有候选父，若有 hash 更小者 → B 不是父
        int[][] dirs = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 }, { 0, 0, -1 } };
        for (int[] d : dirs) {
            int cx = ax + d[0], cy = ay + d[1], cz = az + d[2];
            if (!lexLess(cx, cy, cz, ax, ay, az)) {
                continue;
            }
            if (!unitExists(cx, cy, cz)) {
                continue;
            }
            long h = HashUtil.hashPos(worldSeed ^ cx, cy, cz);
            if (h < bHash) {
                return false;
            }
        }
        return true;
    }

    /** 单元 A、B 是否曼哈顿相邻（6 邻域）。 */
    private static boolean isNeighbor(int ax, int ay, int az, int bx, int by, int bz) {
        int dx = Math.abs(ax - bx), dy = Math.abs(ay - by), dz = Math.abs(az - bz);
        return (dx == 1 && dy == 0 && dz == 0)
                || (dx == 0 && dy == 1 && dz == 0)
                || (dx == 0 && dy == 0 && dz == 1);
    }

    /** 字典序：返回 (ax,ay,az) < (bx,by,bz)。 */
    private static boolean lexLess(int ax, int ay, int az, int bx, int by, int bz) {
        if (ax != bx) return ax < bx;
        if (ay != by) return ay < by;
        return az < bz;
    }

    // ---- 墙材质：LegacyPerlinNoise 低频分区 ----

    private BlockState wall(int x, int y, int z) {
        LegacyPerlinNoise n = matNoise;
        if (n == null) {
            synchronized (this) {
                n = matNoise;
                if (n == null) {
                    n = new LegacyPerlinNoise(
                            RandomSource.create(HashUtil.hashPos(worldSeed ^ MAT_SALT, 0, 0)));
                    matNoise = n;
                }
            }
        }
        // 采样坐标 = 块坐标 × 1/32 ≈ ±67M << 2^31 → LegacyPerlinNoise (int) 强转永不溢出
        return n.generateNoise(x * MAT_FREQ, y * MAT_FREQ, z * MAT_FREQ) > 0.0 ? OBSIDIAN : CRYING_OBSIDIAN;
    }
}

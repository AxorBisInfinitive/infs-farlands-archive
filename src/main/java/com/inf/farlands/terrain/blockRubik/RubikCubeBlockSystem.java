package com.inf.farlands.terrain.blockRubik;

import com.inf.farlands.terrain.BlockSystem;

import java.util.Random;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

/**
 * Rubik 魔方逐块几何系统：整个世界 = 一个巨型魔方，恰好填满可玩范围。
 *
 * 结构（每轴）：黑1 + 色N + 黑1 + 色N + 黑1 + 色N + 黑1（N = 1431655753）
 * 尺寸 3N+4 = 4294967263，范围 [-2147483631, 2147483631]——正侧恰好贴可玩上界，中心原点。
 *
 * 表面（按用户规格）：
 *  - 色板：色段表面（d=1，凹 1 格），1 块厚，显示打乱后的贴纸色（混凝土六色）
 *  - 黑线框：黑段最外层（d=0）黑色；沟槽底（d=1 黑段位置）黑色
 *  - 棱/角（色板交叠，属多面）→ 空气（用户决策）
 *  - 内部（d≥2）→ 空气（内部空心）
 *
 * 着色（用户规格）：seed 直接 decode → 17 次移动（U/D/L/R/F/B × 顺时针/逆时针）
 * 贴纸 = (face, row, col) 6×9，旋转 = 3D 法线/位置旋转（层过滤 + 坐标变换，
 * 数学必然合法可逆——Python 已验证：可逆、打乱逆还原、颜色集合守恒）。
 * 面颜色由种子 shuffle 六色到六面（还原态起点）。
 *
 * 实现：全部 long 运算（local = 坐标 + 2147483631 超 int）。
 */
@SuppressWarnings("null")
public final class RubikCubeBlockSystem implements BlockSystem {

    private static final long N = 1431655753L;
    private static final long SIZE = 3 * N + 4;        // 4294967263
    private static final long OFFSET = (SIZE - 1) / 2; // 2147483631
    private static final long MAX_LOCAL = SIZE - 1;    // 3N+3

    // 面：0=+X(R), 1=-X(L), 2=+Y(U), 3=-Y(D), 4=+Z(F), 5=-Z(B)
    private static final int[][] NORM = {
            { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 }, { 0, 0, -1 }
    };
    /** 局部轴：u = col 方向、v = row 方向（该面视角）。 */
    private static final int[][] UAX = {
            { 0, 0, 1 }, { 0, 0, -1 }, { 1, 0, 0 }, { 1, 0, 0 }, { -1, 0, 0 }, { 1, 0, 0 }
    };
    private static final int[][] VAX = {
            { 0, 1, 0 }, { 0, 1, 0 }, { 0, 0, -1 }, { 0, 0, 1 }, { 0, 1, 0 }, { 0, 1, 0 }
    };

    private static final BlockState[] FACE_COLORS = {
            Blocks.WHITE_CONCRETE.defaultBlockState(),
            Blocks.YELLOW_CONCRETE.defaultBlockState(),
            Blocks.RED_CONCRETE.defaultBlockState(),
            Blocks.ORANGE_CONCRETE.defaultBlockState(),
            Blocks.BLUE_CONCRETE.defaultBlockState(),
            Blocks.GREEN_CONCRETE.defaultBlockState(),
    };
    private static final BlockState BLACK = Blocks.BLACK_CONCRETE.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** 贴纸颜色：STICKERS[face][row*3+col]，值 = FACE_COLORS 索引。 */
    private static final int[][] STICKERS = new int[6][9];

    /** 初始化状态（onLevelLoad 主线程写，fillBlock genPool 读——volatile 发布）。 */
    private static volatile boolean initialized;
    private static long initSeed;

    // ---- 段判定 ----

    /** 段 0..6：0/2/4/6 黑，1/3/5 色。 */
    private static int segOf(long t) {
        if (t == 0) return 0;
        if (t <= N) return 1;
        if (t == N + 1) return 2;
        if (t <= 2 * N + 1) return 3;
        if (t == 2 * N + 2) return 4;
        if (t <= 3 * N + 2) return 5;
        return 6;
    }

    private static boolean isColorSeg(long t) {
        int s = segOf(t);
        return s == 1 || s == 3 || s == 5;
    }

    /** 色段 → 格索引 0..2（段1→0, 段3→1, 段5→2）。 */
    private static int segIndex(long t) {
        int s = segOf(t);
        return s == 1 ? 0 : s == 3 ? 1 : 2;
    }

    // ---- 打乱（用户规格）----

    private static int[] decode(long code) {
        int[] moves = new int[17];
        for (int i = 0; i < 17; i++) {
            moves[i] = (int) (code % 12);
            code /= 12;
        }
        return moves;
    }

    /** 3D 向量绕 axis(0=X,1=Y,2=Z) 旋转，s=±1（从 +axis 看顺时针 = +1）。 */
    private static int[] rotVec(int[] v, int axis, int s) {
        int x = v[0], y = v[1], z = v[2];
        if (axis == 0) return s == 1 ? new int[] { x, z, -y } : new int[] { x, -z, y };
        if (axis == 1) return s == 1 ? new int[] { -z, y, x } : new int[] { z, y, -x };
        return s == 1 ? new int[] { y, -x, z } : new int[] { -y, x, z };
    }

    private static int faceOf(int[] n) {
        for (int i = 0; i < 6; i++) {
            if (n[0] == NORM[i][0] && n[1] == NORM[i][1] && n[2] == NORM[i][2]) {
                return i;
            }
        }
        throw new IllegalStateException("bad normal after rotation");
    }

    /** 格 (r,c) 的 3D 位置：p = n + (c-1)*u + (1-r)*v。 */
    private static int[] pos(int face, int r, int c) {
        int[] n = NORM[face], u = UAX[face], v = VAX[face];
        return new int[] { n[0] + (c - 1) * u[0] + (1 - r) * v[0],
                n[1] + (c - 1) * u[1] + (1 - r) * v[1],
                n[2] + (c - 1) * u[2] + (1 - r) * v[2] };
    }

    /** 应用一次旋转：move 0..11 = 面{U,D,L,R,F,B}[move/2] × 方向{move%2}（0=顺,1=逆，从该面看）。
     * 只旋转该层（位置坐标在 layer 侧）的贴纸；法线/位置同步旋转，颜色跟随。 */
    private static void applyMove(int move) {
        int face = move / 2;              // 0=U,1=D,2=L,3=R,4=F,5=B（面序 NORM 不同，见下）
        boolean cw = move % 2 == 0;
        // 面序映射：U=+Y(2), D=-Y(3), L=-X(1), R=+X(0), F=+Z(4), B=-Z(5)
        int rf;
        switch (face) {
            case 0: rf = 2; break;  // U
            case 1: rf = 3; break;  // D
            case 2: rf = 1; break;  // L
            case 3: rf = 0; break;  // R
            case 4: rf = 4; break;  // F
            default: rf = 5; break; // B
        }
        int axis = rf / 2;
        int layer = rf % 2 == 0 ? 1 : -1;
        int s = (cw ? 1 : -1) * layer; // 从 +axis 看：该面侧顺时针

        int[][] tmp = new int[6][9];
        for (int f = 0; f < 6; f++) {
            System.arraycopy(STICKERS[f], 0, tmp[f], 0, 9);
        }
        for (int f = 0; f < 6; f++) {
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    int[] p = pos(f, r, c);
                    if (p[axis] != layer) {
                        continue; // 层过滤：只旋转该层贴纸
                    }
                    int[] n2 = rotVec(NORM[f], axis, s);
                    int[] p2 = rotVec(p, axis, s);
                    int f2 = faceOf(n2);
                    int[] u2 = UAX[f2], v2 = VAX[f2];
                    int[] d = { p2[0] - n2[0], p2[1] - n2[1], p2[2] - n2[2] };
                    int du = d[0] * u2[0] + d[1] * u2[1] + d[2] * u2[2];
                    int dv = d[0] * v2[0] + d[1] * v2[1] + d[2] * v2[2];
                    int c2 = du + 1;
                    int r2 = 1 - dv;
                    STICKERS[f2][r2 * 3 + c2] = tmp[f][r * 3 + c];
                }
            }
        }
    }

    // ---- 初始化 ----

    private static synchronized void init(long seed) {
        if (initialized && initSeed == seed) {
            return;
        }
        // 还原态：六面六色（种子 shuffle 颜色到面序）
        int[] order = { 0, 1, 2, 3, 4, 5 };
        Random r = new Random(seed);
        for (int i = 5; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        for (int f = 0; f < 6; f++) {
            int color = order[f];
            for (int i = 0; i < 9; i++) {
                STICKERS[f][i] = color;
            }
        }
        // 打乱：seed 直接 decode（用户规格）
        int[] moves = decode(seed);
        for (int m : moves) {
            applyMove(m);
        }
        initSeed = seed;
        initialized = true;
    }

    // ---- BlockSystem ----

    @Override
    public BlockState fillBlock(int x, int y, int z) {
        if (!initialized) {
            return AIR; // 防御：理论不触发（onLevelLoad 先于 fill）
        }
        long lx = (long) x + OFFSET;
        long ly = (long) y + OFFSET;
        long lz = (long) z + OFFSET;
        if (lx < 0 || lx > MAX_LOCAL || ly < 0 || ly > MAX_LOCAL || lz < 0 || lz > MAX_LOCAL) {
            return AIR; // 魔方外
        }

        // 每轴到 ± 表面的深度：0 = 黑线框最外层（段0/6），1 = 色板层（段1/5 表面），99 = 非表面
        int dXp = lx == MAX_LOCAL ? 0 : (lx == MAX_LOCAL - 1 ? 1 : 99);
        int dXn = lx == 0 ? 0 : (lx == 1 ? 1 : 99);
        int dYp = ly == MAX_LOCAL ? 0 : (ly == MAX_LOCAL - 1 ? 1 : 99);
        int dYn = ly == 0 ? 0 : (ly == 1 ? 1 : 99);
        int dZp = lz == MAX_LOCAL ? 0 : (lz == MAX_LOCAL - 1 ? 1 : 99);
        int dZn = lz == 0 ? 0 : (lz == 1 ? 1 : 99);
        int depth = Math.min(Math.min(Math.min(dXp, dXn), Math.min(dYp, dYn)), Math.min(dZp, dZn));
        if (depth > 1) {
            return AIR; // 内部空心
        }

        // 每轴到 ± 表面的深度：0 = 最外层（段0/6），1 = 色板层/黑线框层（段1/5 表面）
        // 色板在最外层（depth 0，段0/6 的色段位置）；黑线框收 1 格（depth 1，段1/5 的黑段位置）——
        // 用户规格："黑色线框往里面收一格"。
        if (depth == 0) {
            // 最外层：色板（其他两轴都色段）→ 贴纸色；黑段位置 → 空气凹坑（露出收 1 格的黑线框）；多面（棱/角）→ 空气
            int faces = 0;
            int face = -1;
            if (dXp == 0) { faces++; face = 0; }
            if (dXn == 0) { faces++; face = 1; }
            if (dYp == 0) { faces++; face = 2; }
            if (dYn == 0) { faces++; face = 3; }
            if (dZp == 0) { faces++; face = 4; }
            if (dZn == 0) { faces++; face = 5; }
            if (faces != 1) {
                return AIR; // 棱/角
            }
            switch (face) {
                case 0:
                    return isColorSeg(ly) && isColorSeg(lz)
                            ? FACE_COLORS[STICKERS[0][segIndex(ly) * 3 + segIndex(lz)]]
                            : AIR;
                case 1:
                    return isColorSeg(ly) && isColorSeg(lz)
                            ? FACE_COLORS[STICKERS[1][segIndex(ly) * 3 + segIndex(lz)]]
                            : AIR;
                case 2:
                    return isColorSeg(lx) && isColorSeg(lz)
                            ? FACE_COLORS[STICKERS[2][segIndex(lx) * 3 + segIndex(lz)]]
                            : AIR;
                case 3:
                    return isColorSeg(lx) && isColorSeg(lz)
                            ? FACE_COLORS[STICKERS[3][segIndex(lx) * 3 + segIndex(lz)]]
                            : AIR;
                case 4:
                    return isColorSeg(lx) && isColorSeg(ly)
                            ? FACE_COLORS[STICKERS[4][segIndex(lx) * 3 + segIndex(ly)]]
                            : AIR;
                default:
                    return isColorSeg(lx) && isColorSeg(ly)
                            ? FACE_COLORS[STICKERS[5][segIndex(lx) * 3 + segIndex(ly)]]
                            : AIR;
            }
        }

        // depth == 1：黑线框层（收 1 格）——黑段位置黑色；色段位置空气（色板 1 块厚下面是空心）；多面 → 空气
        int faces = 0;
        int face = -1;
        if (dXp == 1) { faces++; face = 0; }
        if (dXn == 1) { faces++; face = 1; }
        if (dYp == 1) { faces++; face = 2; }
        if (dYn == 1) { faces++; face = 3; }
        if (dZp == 1) { faces++; face = 4; }
        if (dZn == 1) { faces++; face = 5; }
        if (faces != 1) {
            return AIR; // 棱/角
        }
        switch (face) {
            case 0: // +X
                return isColorSeg(ly) && isColorSeg(lz) ? AIR : BLACK;
            case 1: // -X
                return isColorSeg(ly) && isColorSeg(lz) ? AIR : BLACK;
            case 2: // +Y
                return isColorSeg(lx) && isColorSeg(lz) ? AIR : BLACK;
            case 3: // -Y
                return isColorSeg(lx) && isColorSeg(lz) ? AIR : BLACK;
            case 4: // +Z
                return isColorSeg(lx) && isColorSeg(ly) ? AIR : BLACK;
            default: // -Z
                return isColorSeg(lx) && isColorSeg(ly) ? AIR : BLACK;
        }
    }

    @Override
    public Aquifer.FluidPicker createFluidPicker(NoiseGeneratorSettings settings) {
        // 空气 picker：魔方无流体（同其他 block 系统）
        return (x, y, z) -> new Aquifer.FluidStatus(Integer.MIN_VALUE, Blocks.AIR.defaultBlockState());
    }

    @Override
    public void onLevelLoad(long seed) {
        init(seed);
    }
}

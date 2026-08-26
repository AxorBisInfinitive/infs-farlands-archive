package com.inf.farlands.light;

/**
 * 列级非空掩码访问器（LevelChunkSectionMixin 实现）。
 *
 * 掩码：short[256]（每列 x+z*16 一个 16-bit 行掩码，第 y 位 = 该行有非空方块）。
 * fillFrom（findLowestSourceYAll）查掩码跳过全空列/空气行——免逐格
 * getBlockState（palette 查找）——塔顶露天世界 fillFrom 从 14 万格/chunk
 * 降到只有方块行（JFR farlands-gen findLowestSourceYAll 占 80%）。
 */
public interface IColumnMasks {
    /** 返回该 section 的列掩码（懒创建：首次调用或 read 后重建——扫 4096 格）。 */
    short[] farlands$ensureColumnMasks();
}

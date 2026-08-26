package com.inf.farlands.terrain;

/** 噪声系统类型（Config.noiseSystem）。 */
public enum NoiseSystemType {
    /** vanilla 1.21.1 噪声链（worldgen settings 派生，无 surface rules——管线裸地形）。 */
    VANILLA,
    /** beta 1.7.3 五通道八度噪声（LegacyPerlinNoise，边境之地地形）。 */
    BETA_1_7_3,
    /** 纯空气：什么都不生成（VOID 虚空世界）。 */
    VOID
}

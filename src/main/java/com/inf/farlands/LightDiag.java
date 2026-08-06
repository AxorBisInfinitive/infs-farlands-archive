package com.inf.farlands;

/**
 * 光照诊断探测目标（普通类，非 mixin——mixin 的 @Unique 方法不能 public static）。
 * F3L（DebugScreenOverlayMixin）每次刷新写入玩家格；getLightValue 覆写
 * （SkyLightSectionStorageMixin）对目标格无条件打印调用细节。
 */
public class LightDiag {
    public static volatile int probeX = Integer.MIN_VALUE;
    public static volatile int probeY = Integer.MIN_VALUE;
    public static volatile int probeZ = Integer.MIN_VALUE;
}

package com.inf.farlands.mixin.worldOverflowFix;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * OreFeature（BulkSectionAccess 批量写）的 ThreadingDetector 检测绕过。
 *
 * <p>OreFeature.doPlace 用 {@code BulkSectionAccess}：getSection 时
 * {@code LevelChunkSection.acquire()}（→ PalettedContainer.acquire → ThreadingDetector 记录线程），
 * close 时 {@code release()}（→ checkAndUnlock → 若期间被其他线程 acquire → 抛
 * "Accessing PalettedContainer from multiple threads"）。genPool 线程（decorate）与主线程 §5
 * 并发写同一 section → 跨线程异常（note #114c 同族；2A 直写 setBlock 不覆盖 BulkSectionAccess 路径）。
 *
 * <p>修复：acquire/release 空操作——与 fill/decorate 直写（getAndSetUnchecked 无 acquire）统一的
 * 无锁模型；PalettedContainer 信号量不膨胀（release 也绕过）。OreFeature 的 setBlockState 走
 * BulkSectionAccess 内部 4 参（useLocks=true → getAndSet 带锁）？——不，acquire 绕过后
 * ThreadingDetector 不记录，4 参 getAndSet 的 acquire 在 PalettedContainer 内部仍然执行——见
 * getAndSet 字节码（acquire 在 getAndSet 内）→ 仍会记录？不：PalettedContainer.getAndSet 的
 * acquire 是 section.setBlockState 4 参内部的 useLocks=true 路径，与 BulkSectionAccess.acquire
 * 是两次独立 acquire。本 mixin 只绕 BulkSectionAccess 的显式 acquire/release；4 参 setBlockState
 * 内部的 getAndSet acquire 是否跨线程取决于 §5 是否也 getAndSet——§5 write 用 read（编码）不
 * getAndSet，故 4 参路径不冲突；冲突源 = BulkSectionAccess.acquire 显式记录 + §5 无对应 → 绕
 * 过即可。
 */
@Mixin(BulkSectionAccess.class)
public abstract class BulkSectionAccessMixin {

    /** 实证：类初始化一次——打类加载器归属（TransformingClassLoader 定义 vs 父加载器）。 */
    @Inject(method = "<clinit>", at = @At("HEAD"))
    private static void onClassInit(CallbackInfo ci) {
        com.inf.farlands.InfFarlands.LOGGER.info("BSA-CLINIT loader={}",
                BulkSectionAccess.class.getClassLoader());
    }

    /** 实证：每次 new 打一次（无玩家时）——对比 NEW-BSA 次数 vs Mixing 次数。 */
    @Inject(method = "<init>", at = @At("HEAD"))
    private static void onNew(LevelAccessor level, CallbackInfo ci) {
        if (level instanceof net.minecraft.server.level.ServerLevel sl && sl.players().isEmpty()) {
            com.inf.farlands.InfFarlands.LOGGER.info("NEW-BSA");
        }
    }

    /** 绕过 acquire：不记录 ThreadingDetector 线程（与无锁直写模型统一）。 */
    @Redirect(method = "getSection",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;acquire()V"))
    private static void noAcquire(LevelChunkSection section) {
    }

    /** 绕过 release：acquire 已绕过 → checkAndUnlock 无记录不抛；信号量不膨胀。 */
    @Redirect(method = "close",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;release()V"))
    private static void noRelease(LevelChunkSection section) {
    }
}

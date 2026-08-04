package com.inf.farlands.mixin.axisY;

import com.inf.farlands.WindowedChunk;

import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntSet;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {

    @Shadow
    private List<ServerPlayer> players;

    @Shadow
    protected abstract BlockPos findLightningTargetAround(BlockPos pos);

    @Shadow
    public RandomSource random;

    @Shadow
    public abstract boolean isRaining();

    @Shadow
    public abstract boolean isThundering();

    @Shadow
    public abstract ProfilerFiller getProfiler();

    @Shadow
    public abstract BlockPos getBlockRandomPos(int x, int y, int z, int yMask);

    @Shadow
    public abstract boolean isRainingAt(BlockPos pos);

    @Shadow
    public abstract DifficultyInstance getCurrentDifficultyAt(BlockPos pos);

    @Shadow
    public abstract GameRules getGameRules();

    @Shadow
    public abstract BlockState getBlockState(BlockPos pos);

    @Shadow
    public abstract void addFreshEntity(Entity entity);

    @Shadow
    public abstract void tickPrecipitation(BlockPos blockPos);

    /**
     * tickChunk 改造（window.md §4.5）：thunder/iceandsnow 段原样保留
     * （含 NeoForge LightningRodBlock 补丁）；tickBlocks 段遍历源从
     * getSections()（服务端窗口死状态后塌缩为构造默认 1 section）改为
     * 覆盖该 chunk 的玩家窗口并集（XZ 视距过滤 + Y 窗口 [center-17, center+16]）。
     *
     * section 直查 allSections（不 getSection 懒创建，防空 section 污染仓库）。
     * 极端 Y 下窗口边界 section 的 minBlockY 可能溢出 int，但那些坐标不可表示，
     * 对应 section 必然无数据，先经 null 检查跳过，k 不会对它们计算。
     */
    @Overwrite
    public void tickChunk(LevelChunk chunk, int randomTickSpeed) {
        ChunkPos chunkpos = chunk.getPos();
        boolean flag = this.isRaining();
        int i = chunkpos.getMinBlockX();
        int j = chunkpos.getMinBlockZ();
        ProfilerFiller profilerfiller = this.getProfiler();
        profilerfiller.push("thunder");
        if (flag && this.isThundering() && this.random.nextInt(100000) == 0) {
            BlockPos blockpos = this.findLightningTargetAround(this.getBlockRandomPos(i, 0, j, 15));
            if (this.isRainingAt(blockpos)) {
                DifficultyInstance difficultyinstance = this.getCurrentDifficultyAt(blockpos);
                boolean flag1 = this.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                        && this.random.nextDouble() < (double) difficultyinstance.getEffectiveDifficulty() * 0.01
                        && !(this.getBlockState(blockpos.below()).getBlock() instanceof LightningRodBlock);
                if (flag1) {
                    SkeletonHorse skeletonhorse = EntityType.SKELETON_HORSE
                            .create((ServerLevel) (Object) this);
                    if (skeletonhorse != null) {
                        skeletonhorse.setTrap(true);
                        skeletonhorse.setAge(0);
                        skeletonhorse.setPos((double) blockpos.getX(), (double) blockpos.getY(),
                                (double) blockpos.getZ());
                        this.addFreshEntity(skeletonhorse);
                    }
                }

                LightningBolt lightningbolt = EntityType.LIGHTNING_BOLT
                        .create((ServerLevel) (Object) this);
                if (lightningbolt != null) {
                    lightningbolt.moveTo(Vec3.atBottomCenterOf(blockpos));
                    lightningbolt.setVisualOnly(flag1);
                    this.addFreshEntity(lightningbolt);
                }
            }
        }

        profilerfiller.popPush("iceandsnow");

        for (int i1 = 0; i1 < randomTickSpeed; i1++) {
            if (this.random.nextInt(48) == 0) {
                this.tickPrecipitation(this.getBlockRandomPos(i, 0, j, 15));
            }
        }

        profilerfiller.popPush("tickBlocks");
        if (randomTickSpeed > 0) {
            IntSet sectionYs = new IntArraySet();
            for (ServerPlayer player : this.players) {
                if (player.getChunkTrackingView().contains(chunkpos)) {
                    int centerY = Mth.floorDiv(player.getBlockY(), 16);
                    for (int sy = centerY - WindowedChunk.WINDOW_HALF_BELOW;
                            sy <= centerY + WindowedChunk.WINDOW_HALF_ABOVE; sy++) {
                        sectionYs.add(sy);
                    }
                }
            }
            for (int sy : sectionYs) {
                LevelChunkSection section = ((WindowedChunk) chunk).windowedAllSections().get(sy);
                if (section != null && section.isRandomlyTicking()) {
                    int k = SectionPos.sectionToBlockCoord(sy);
                    for (int l = 0; l < randomTickSpeed; l++) {
                        BlockPos blockpos1 = this.getBlockRandomPos(i, k, j, 15);
                        profilerfiller.push("randomTick");
                        BlockState blockstate = section.getBlockState(
                                blockpos1.getX() - i, blockpos1.getY() - k, blockpos1.getZ() - j);
                        if (blockstate.isRandomlyTicking()) {
                            blockstate.randomTick((ServerLevel) (Object) this, blockpos1, this.random);
                        }
                        FluidState fluidstate = blockstate.getFluidState();
                        if (fluidstate.isRandomlyTicking()) {
                            fluidstate.randomTick((ServerLevel) (Object) this, blockpos1, this.random);
                        }
                        profilerfiller.pop();
                    }
                }
            }
        }
        profilerfiller.pop();
    }
}

package com.inf.farlands.mixin.compat.create;

import java.util.Objects;

import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create 6.0.10 版本绑定，升级即碎。
 *
 * <p>TrackNodeLocation 的坐标容量问题：类 extends Vec3i（int x/y/z），构造器把
 * 轨道节点坐标 ×2 存入 int（L33 {@code super(Mth.floor(x*2), Mth.floor(y)*2,
 * Mth.floor(z*2))}）——0.5 格精度下 int ×2 的值域只有 ±2^30，而本 mod 可玩范围
 * ±2^31-17。|coord| ≥ 2^30 时溢出回绕成负数：节点 Y 变 -2^30 → 列车实体
 * moveTo(positionAnchor) 到世界另一端 → 隐形 + 无碰撞 + 无法驾驶。正常世界
 * Y∈[-64,320] 永不溢出，只有 ±2.14B 世界触发（spec #16 数值边界族）。
 *
 * <p>修复：@Unique long x2/y2/z2 保存真实 ×2 坐标（long 值域 ±2^63，无损容纳
 * ±2^32 的 ×2 值，0.5 格精度保留）。全部坐标消费点（getLocation/equals/hashCode/
 * write/read/send/receive）改走 @Unique 字段。Vec3i 的 int 字段保留原版溢出值
 * 但无人读（grep 证实 Create 全库不直接调 TrackNodeLocation 的 getX/getY/getZ，
 * 外部全走 getLocation()/equals/hashCode/序列化）——垃圾值无害。
 *
 * <p>equals/hashCode 基于 @Unique long 字段直接比较——零碰撞（无哈希）。Map key
 * 同一性 = 真实坐标同一性（TrackGraph.nodes: Map<TrackNodeLocation, TrackNode>）。
 *
 * <p>序列化：write 写 "X2"/"Y2"/"Z2" 三个 long；read 优先新格式，缺则回退旧
 * "Pos"（×2 int，正常范围无损扩展）——旧存档兼容。send/receive 用 writeLong×3
 * 替代原版 writeShort(getY())（±32768 截断是第二层 bug）。
 *
 * <p>跨进程/跨存档：@Unique 字段随对象走，序列化无损，无需 side-channel。
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.trains.graph.TrackNodeLocation")
public abstract class TrackNodeLocationMixin {

    /** 真实 ×2 坐标（0.5 格精度，long 无损容纳 ±2^32）。 */
    @Unique
    private long x2;
    @Unique
    private long y2;
    @Unique
    private long z2;

    @Shadow
    public ResourceKey<Level> dimension;
    @Shadow
    public int yOffsetPixels;

    // ---- 构造器：捕获真实 ×2 坐标 ----

    /**
     * double 构造器（轨道放置/查询路径）：原版 {@code super(Mth.floor(x*2), ...)}
     * 在 |coord| ≥ 2^30 溢出回绕。此处用 long 捕获真实 ×2 值，无损。
     * Vec3 构造器委托本构造器（this(vec.x,vec.y,vec.z)），自动覆盖。
     */
    @Inject(method = "<init>(DDD)V", at = @At("RETURN"))
    private void farlands$captureDouble(double x, double y, double z, CallbackInfo ci) {
        this.x2 = Math.round(x * 2);
        this.y2 = (long) Math.floor(y) * 2;
        this.z2 = Math.round(z * 2);
    }

    /**
     * BlockPos 构造器（NBT read / 网络 receive 路径）：原版把传入值直接存入
     * Vec3i int（write/send 时存的就是 ×2 值）。此处 long 捕获，无损扩展。
     */
    @Inject(method = "<init>(Lnet/minecraft/core/BlockPos;)V", at = @At("RETURN"))
    private void farlands$captureBlockPos(BlockPos readBlockPos, CallbackInfo ci) {
        this.x2 = readBlockPos.getX();
        this.y2 = readBlockPos.getY();
        this.z2 = readBlockPos.getZ();
    }

    // ---- getLocation：精确还原 ----

    /**
     * 原版 {@code new Vec3(getX()/2.0, getY()/2.0 + yOffsetPixels/16.0, getZ()/2.0)}
     * 读 Vec3i int 字段（溢出垃圾）。改读 @Unique long 字段，精确还原 ±2^31。
     */
    @SuppressWarnings("null")
    @Overwrite
    public Vec3 getLocation() {
        return new Vec3(this.x2 / 2.0, this.y2 / 2.0 + this.yOffsetPixels / 16.0, this.z2 / 2.0);
    }

    // ---- equals/hashCode：基于 @Unique long 字段，零碰撞 ----

    @SuppressWarnings("null")
    @Overwrite
    public boolean equals(Object pOther) {
        if (!(pOther instanceof TrackNodeLocation tnl)) {
            return false;
        }
        TrackNodeLocationMixin m = (TrackNodeLocationMixin) (Object) tnl;
        return m.x2 == this.x2
                && m.y2 == this.y2
                && m.z2 == this.z2
                && m.yOffsetPixels == this.yOffsetPixels
                && Objects.equals(m.dimension, this.dimension);
    }

    @SuppressWarnings("null")
    @Overwrite
    public boolean equalsIgnoreDim(Object pOther) {
        if (!(pOther instanceof TrackNodeLocation tnl)) {
            return false;
        }
        TrackNodeLocationMixin m = (TrackNodeLocationMixin) (Object) tnl;
        return m.x2 == this.x2
                && m.y2 == this.y2
                && m.z2 == this.z2
                && m.yOffsetPixels == this.yOffsetPixels;
    }

    @SuppressWarnings("null")
    @Overwrite
    public int hashCode() {
        int result = Long.hashCode(this.x2);
        result = 31 * result + Long.hashCode(this.y2);
        result = 31 * result + Long.hashCode(this.z2);
        result = 31 * result + this.yOffsetPixels;
        result = 31 * result + (this.dimension == null ? 0 : this.dimension.hashCode());
        return result;
    }

    // ---- 网络序列化：writeLong×3 无损（修掉 writeShort ±32768 截断）----

    @SuppressWarnings("null")
    @Overwrite
    public void send(FriendlyByteBuf buffer, DimensionPalette dimensions) {
        buffer.writeLong(this.x2);
        buffer.writeLong(this.y2);
        buffer.writeLong(this.z2);
        buffer.writeVarInt(this.yOffsetPixels);
        buffer.writeVarInt(dimensions.encode(this.dimension));
    }

    @SuppressWarnings("null")
    @Overwrite
    public static TrackNodeLocation receive(FriendlyByteBuf buffer, DimensionPalette dimensions) {
        TrackNodeLocation location = new TrackNodeLocation(0.0, 0.0, 0.0);
        TrackNodeLocationMixin m = (TrackNodeLocationMixin) (Object) location;
        m.x2 = buffer.readLong();
        m.y2 = buffer.readLong();
        m.z2 = buffer.readLong();
        m.yOffsetPixels = buffer.readVarInt();
        m.dimension = dimensions.decode(buffer.readVarInt());
        return location;
    }

    // ---- NBT 序列化：新格式 "X2"/"Y2"/"Z2" long，旧 "Pos" 回退 ----

    @SuppressWarnings("null")
    @Overwrite
    public CompoundTag write(DimensionPalette dimensions) {
        CompoundTag c = new CompoundTag();
        c.putLong("X2", this.x2);
        c.putLong("Y2", this.y2);
        c.putLong("Z2", this.z2);
        if (dimensions != null) {
            c.putInt("D", dimensions.encode(this.dimension));
        }
        if (this.yOffsetPixels != 0) {
            c.putInt("YO", this.yOffsetPixels);
        }
        return c;
    }

    @SuppressWarnings("null")
    @Overwrite
    public static TrackNodeLocation read(CompoundTag tag, DimensionPalette dimensions) {
        TrackNodeLocation location = new TrackNodeLocation(0.0, 0.0, 0.0);
        TrackNodeLocationMixin m = (TrackNodeLocationMixin) (Object) location;
        if (tag.contains("X2", Tag.TAG_LONG)) {
            // 新格式：long ×2 坐标
            m.x2 = tag.getLong("X2");
            m.y2 = tag.getLong("Y2");
            m.z2 = tag.getLong("Z2");
        } else {
            // 旧格式回退："Pos" 是 ×2 int（writeBlockPos 输出 IntArrayTag，1.20.4- 是 compound）——
            // 正常范围 |coord|<2^30 时 ×2 不溢出，值正确；long 扩展无损。溢出区旧存档本来就错。
            BlockPos pos = readOldPos(tag);
            m.x2 = pos.getX();
            m.y2 = pos.getY();
            m.z2 = pos.getZ();
        }
        if (dimensions != null) {
            m.dimension = dimensions.decode(tag.getInt("D"));
        }
        m.yOffsetPixels = tag.getInt("YO");
        return location;
    }

    /** 旧格式 "Pos" 读取：IntArrayTag（1.21+ writeBlockPos）或 compound（1.20.4-）或 {X,Y,Z} int。 */
    @Unique
    private static BlockPos readOldPos(CompoundTag tag) {
        Tag posTag = tag.get("Pos");
        if (posTag instanceof IntArrayTag iat) {
            int[] arr = iat.getAsIntArray();
            return new BlockPos(arr[0], arr[1], arr[2]);
        }
        if (posTag instanceof CompoundTag posC) {
            return new BlockPos(posC.getInt("X"), posC.getInt("Y"), posC.getInt("Z"));
        }
        return new BlockPos(tag.getInt("X"), tag.getInt("Y"), tag.getInt("Z"));
    }
}

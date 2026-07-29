package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import com.mojang.serialization.Codec;

import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkSerializer.class)
public class ChunkSerializerMixin {

    private static final Field F_ALL_SECTIONS;
    private static final Field F_LHA;
    private static final Codec<PalettedContainer<BlockState>> BLOCK_EC;
    private static final Method MAKE_BIOME_CODEC;
    private static final Method M_BUILD_WINDOW;

    static {
        try {
            F_ALL_SECTIONS = ChunkAccess.class.getDeclaredField("allSections");
            F_ALL_SECTIONS.setAccessible(true);
            F_LHA = ChunkAccess.class.getDeclaredField("levelHeightAccessor");
            F_LHA.setAccessible(true);

            Field bf = ChunkSerializer.class.getDeclaredField("BLOCK_STATE_CODEC");
            bf.setAccessible(true);
            @SuppressWarnings("unchecked")
            Codec<PalettedContainer<BlockState>> c = (Codec<PalettedContainer<BlockState>>) bf.get(null);
            BLOCK_EC = c;

            MAKE_BIOME_CODEC = ChunkSerializer.class.getDeclaredMethod("makeBiomeCodec", Registry.class);
            MAKE_BIOME_CODEC.setAccessible(true);

            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Redirect(method = "write", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    @SuppressWarnings("unchecked")
    private static LevelChunkSection[] redirectGetSections(ChunkAccess chunk) {
        try {
            LevelHeightAccessor lha = (LevelHeightAccessor) F_LHA.get(chunk);
            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);
            int min = chunk.getMinSection(), max = chunk.getMaxSection();
            LevelChunkSection[] arr = new LevelChunkSection[max - min];
            for (int i = min; i < max; i++) {
                LevelChunkSection s = all.get(i);
                if (s == null) {
                    s = chunk.getSection(lha.getSectionIndexFromSectionY(i));
                }
                arr[i - min] = s;
            }
            return arr;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    @Inject(method = "write", at = @At("RETURN"), cancellable = true)
    private static void fixWriteReturn(ServerLevel level, ChunkAccess chunk, CallbackInfoReturnable<CompoundTag> cir) {
        try {
            CompoundTag tag = cir.getReturnValue();
            Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
            Codec<PalettedContainerRO<Holder<Biome>>> bioCodec = (Codec<PalettedContainerRO<Holder<Biome>>>) MAKE_BIOME_CODEC.invoke(null, biomes);
            LevelLightEngine le = level.getChunkSource().getLightEngine();

            tag.remove("sections");
            ListTag sections = new ListTag();
            LevelChunkSection[] secs = chunk.getSections();

            for (int i = 0; i < secs.length; i++) {
                LevelChunkSection s = secs[i];
                int sectionY = chunk.getSectionYFromSectionIndex(i);

                DataLayer blockLight = le.getLayerListener(LightLayer.BLOCK)
                        .getDataLayerData(SectionPos.of(chunk.getPos(), sectionY));
                DataLayer skyLight = le.getLayerListener(LightLayer.SKY)
                        .getDataLayerData(SectionPos.of(chunk.getPos(), sectionY));

                boolean hasData = (s != null && !s.hasOnlyAir())
                        || (blockLight != null && !blockLight.isEmpty())
                        || (skyLight != null && !skyLight.isEmpty());

                if (!hasData) continue;

                CompoundTag entry = new CompoundTag();
                if (s != null && !s.hasOnlyAir()) {
                    entry.put("block_states",
                            BLOCK_EC.encodeStart(NbtOps.INSTANCE, s.getStates()).getOrThrow());
                    entry.put("biomes",
                            bioCodec.encodeStart(NbtOps.INSTANCE, s.getBiomes()).getOrThrow());
                }
                if (blockLight != null && !blockLight.isEmpty()) {
                    entry.putByteArray("BlockLight", blockLight.getData());
                }
                if (skyLight != null && !skyLight.isEmpty()) {
                    entry.putByteArray("SkyLight", skyLight.getData());
                }
                entry.putInt("Y", sectionY);
                sections.add(entry);
            }

            tag.put("sections", sections);
            tag.putInt("yPos", chunk.getMinSection());
            cir.setReturnValue(tag);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    @Inject(method = "read", at = @At("RETURN"), cancellable = true)
    private static void fixReadReturn(ServerLevel level,
            net.minecraft.world.entity.ai.village.poi.PoiManager poiManager,
            net.minecraft.world.level.chunk.storage.RegionStorageInfo regionStorageInfo,
            net.minecraft.world.level.ChunkPos pos, CompoundTag tag,
            CallbackInfoReturnable<ProtoChunk> cir) {
        try {
            ProtoChunk proto = cir.getReturnValue();
            ChunkAccess target = proto instanceof ImposterProtoChunk ipc ? ipc.getWrapped() : proto;
            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(target);

            Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
            Codec<PalettedContainerRO<Holder<Biome>>> bioCodec = (Codec<PalettedContainerRO<Holder<Biome>>>) MAKE_BIOME_CODEC.invoke(null, biomes);

            ListTag list = tag.getList("sections", 10);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                int sectionY = entry.contains("Y", 3) ? entry.getInt("Y") : entry.getByte("Y");

                LevelChunkSection s;
                if (entry.contains("block_states", 10) && entry.contains("biomes", 10)) {
                    PalettedContainer<BlockState> states = BLOCK_EC
                            .parse(NbtOps.INSTANCE, entry.getCompound("block_states"))
                            .getOrThrow(ChunkSerializer.ChunkReadException::new);
                    @SuppressWarnings("unchecked")
                    PalettedContainerRO<Holder<Biome>> bios = (PalettedContainerRO<Holder<Biome>>) bioCodec
                            .parse(NbtOps.INSTANCE, entry.getCompound("biomes"))
                            .getOrThrow(ChunkSerializer.ChunkReadException::new);
                    s = new LevelChunkSection(states, (PalettedContainerRO<Holder<Biome>>) bios);
                } else {
                    s = new LevelChunkSection(biomes);
                }
                all.put(sectionY, s);

                if (target instanceof net.minecraft.world.level.chunk.LevelChunk lc) {
                    try {
                        Field wmy = F_LHA.getDeclaringClass().getDeclaredField("windowMinY");
                        // Use LHAHelper pattern — find field by suffix
                        for (Field f : ChunkAccess.class.getDeclaredFields()) {
                            if (f.getName().endsWith("windowMinY")) {
                                f.setAccessible(true);
                                int currentWy = f.getInt(target);
                                if (sectionY < currentWy) f.setInt(target, sectionY);
                                break;
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }

            // rebuild window to cover loaded sections
            if (!all.isEmpty()) {
                int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
                for (int sy : all.keySet()) {
                    if (sy < minY) minY = sy;
                    if (sy > maxY) maxY = sy;
                }
                M_BUILD_WINDOW.invoke(target, minY, maxY);
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}

package com.inf.farlands.mixin;

import com.inf.farlands.Config;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PerlinNoise.class)
public class PerlinNoiseMixin {

    @Shadow
    @Final
    private ImprovedNoise[] noiseLevels;

    @Shadow
    @Final
    private DoubleList amplitudes;

    @Shadow
    private double lowestFreqInputFactor;

    @Shadow
    private double lowestFreqValueFactor;

    /**
     * 3-parameter getValue: no wrapping, configurable octave acceleration.
     */
    @Overwrite
    public double getValue(double x, double y, double z) {
        double sum = 0.0;
        double inputFactor = this.lowestFreqInputFactor;
        double valueFactor = this.lowestFreqValueFactor;
        int accelThreshold = Config.octaveAccelThreshold;
        double multiplier = Config.accelMultiplier;
        boolean farLands = Config.enableFarLands && this.noiseLevels.length >= 9;

        for (int i = 0; i < this.noiseLevels.length; i++) {
            ImprovedNoise noise = this.noiseLevels[i];
            if (noise != null) {
                double nx = x * inputFactor;
                double ny = y * inputFactor;
                double nz = z * inputFactor;
                if (!farLands) { nx = PerlinNoise.wrap(nx); ny = PerlinNoise.wrap(ny); nz = PerlinNoise.wrap(nz); }
                sum += this.amplitudes.getDouble(i) * valueFactor * noise.noise(nx, ny, nz, 0.0, 0.0);
            }
            inputFactor *= farLands && i >= accelThreshold ? multiplier : 2.0;
            valueFactor /= 2.0;
        }
        return sum;
    }

    /**
     * 6-parameter getValue.
     */
    @Overwrite
    public double getValue(double x, double y, double z, double yScale, double yMax, boolean useFixedY) {
        double inputFactor = this.lowestFreqInputFactor;
        double valueFactor = this.lowestFreqValueFactor;
        int accelThreshold = Config.octaveAccelThreshold;
        double multiplier = Config.accelMultiplier;
        double sum = 0.0;
        boolean farLands = Config.enableFarLands && this.noiseLevels.length >= 9;

        for (int i = 0; i < this.noiseLevels.length; i++) {
            ImprovedNoise noise = this.noiseLevels[i];
            if (noise != null) {
                double nx = x * inputFactor;
                double ny = useFixedY ? -noise.yo : y * inputFactor;
                double nz = z * inputFactor;
                if (!farLands) {
                    if (!useFixedY) ny = PerlinNoise.wrap(ny);
                    nx = PerlinNoise.wrap(nx);
                    nz = PerlinNoise.wrap(nz);
                }
                sum += this.amplitudes.getDouble(i) * valueFactor * noise.noise(nx, ny, nz, yScale * inputFactor, yMax * inputFactor);
            }
            inputFactor *= farLands && i >= accelThreshold ? multiplier : 2.0;
            valueFactor /= 2.0;
        }
        return sum;
    }
}

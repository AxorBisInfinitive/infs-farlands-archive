package com.inf.farlands.mixin;

import com.inf.farlands.Config;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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
        int threshold = Config.octaveAccelThreshold;
        double multiplier = Config.accelMultiplier;
        boolean farLands = Config.enableFarLands && this.noiseLevels.length >= threshold;

        for (int i = 0; i < this.noiseLevels.length; i++) {
            ImprovedNoise noise = this.noiseLevels[i];
            if (noise != null) {
                sum +=
                    this.amplitudes.getDouble(i) *
                    valueFactor *
                    noise.noise(
                        farLands ? x * inputFactor : PerlinNoise.wrap(x * inputFactor),
                        farLands ? y * inputFactor : PerlinNoise.wrap(y * inputFactor),
                        farLands ? z * inputFactor : PerlinNoise.wrap(z * inputFactor),
                        0.0,
                        0.0
                    );
            }
            inputFactor *= farLands && i >= threshold ? multiplier : 2.0;
            valueFactor /= 2.0;
        }
        return sum;
    }

    /**
     * 6-parameter getValue: no wrapping, configurable octave acceleration.
     */
    @Overwrite
    public double getValue(
        double x,
        double y,
        double z,
        double yScale,
        double yMax,
        boolean useFixedY
    ) {
        double inputFactor = this.lowestFreqInputFactor;
        double valueFactor = this.lowestFreqValueFactor;
        int threshold = Config.octaveAccelThreshold;
        double multiplier = Config.accelMultiplier;
        double sum = 0.0;
        boolean farLands = Config.enableFarLands && this.noiseLevels.length >= threshold;

        for (int i = 0; i < this.noiseLevels.length; i++) {
            ImprovedNoise noise = this.noiseLevels[i];
            if (noise != null) {
                sum +=
                    this.amplitudes.getDouble(i) *
                    valueFactor *
                    noise.noise(
                        farLands ? x * inputFactor : PerlinNoise.wrap(x * inputFactor),
                        farLands
                            ? (useFixedY ? -noise.yo : y * inputFactor)
                            : (useFixedY ? -noise.yo : PerlinNoise.wrap(y * inputFactor)),
                        farLands ? z * inputFactor : PerlinNoise.wrap(z * inputFactor),
                        yScale * inputFactor,
                        yMax * inputFactor
                    );
            }
            inputFactor *= farLands && i >= threshold ? multiplier : 2.0;
            valueFactor /= 2.0;
        }
        return sum;
    }

    @Inject(method = "wrap", at = @At("TAIL"), cancellable = true)
    private static void undoFarlandsPatch(
        double value,
        CallbackInfoReturnable<Double> cir
    ) {
    }
}

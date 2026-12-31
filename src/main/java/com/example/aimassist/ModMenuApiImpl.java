package com.example.aimassist;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public class ModMenuApiImpl implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> {
            AimAssistConfig cfg = AimAssistConfig.INSTANCE;

            ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.literal("Block Aim Assist"))
                .setSavingRunnable(AimAssistConfig::save);

            ConfigEntryBuilder eb = builder.entryBuilder();

            // ── Aim Assist ────────────────────────────────────────────────────
            ConfigCategory aim = builder.getOrCreateCategory(Component.literal("Aim Assist"));

            aim.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.aimEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Toggle aim assist (also F4 in-game)."))
                .setSaveConsumer(v -> cfg.aimEnabled = v)
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Range"), cfg.aimRange)
                .setDefaultValue(4.5)
                .setTooltip(Component.literal("Max block distance to snap towards."))
                .setSaveConsumer(v -> cfg.aimRange = Math.max(1, v))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Focus (degrees)"), cfg.aimFov)
                .setDefaultValue(30.0)
                .setTooltip(Component.literal("Controls how strongly off-center blocks are penalised. Lower = tighter focus on blocks directly in front. Higher = more willing to snap sideways. No hard cutoff — scoring is continuous."))
                .setSaveConsumer(v -> cfg.aimFov = Mth.clamp(v, 1, 90))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Speed"), cfg.aimSpeed)
                .setDefaultValue(0.35)
                .setTooltip(Component.literal("Lerp factor per tick (0.1 = slow, 0.35 = default, 0.8 = very fast)."))
                .setSaveConsumer(v -> cfg.aimSpeed = Mth.clamp(v, 0.01, 1.0))
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Only When Breaking"), cfg.aimOnlyBreaking)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only assist while left-click (mining) is held."))
                .setSaveConsumer(v -> cfg.aimOnlyBreaking = v)
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Only When Placing"), cfg.aimOnlyPlacing)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only assist while right-click (placing) is held."))
                .setSaveConsumer(v -> cfg.aimOnlyPlacing = v)
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Only When Crouching"), cfg.aimOnlyCrouching)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only assist while sneaking (Shift)."))
                .setSaveConsumer(v -> cfg.aimOnlyCrouching = v)
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Pause Mining While Moving"), cfg.aimPauseMining)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Cancel block-break progress each tick while aim assist is moving to a target. Mining resumes once the crosshair enters the stop zone."))
                .setSaveConsumer(v -> cfg.aimPauseMining = v)
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Require Reaching Goal To Mine"), cfg.aimRequireLockToMine)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Blocks mining entirely until the crosshair has been in the stop zone for a randomized delay (Min/Max Delay below) — instead of an instant, frame-perfect start the moment it lands, mimics a brief human hesitation/confirmation first. Works with both Aim Assist and the standalone Mining Guide tab (aiming there yourself)."))
                .setSaveConsumer(v -> cfg.aimRequireLockToMine = v)
                .build());

            aim.addEntry(eb.startIntField(Component.literal("  Min Delay (ticks)"), cfg.aimRequireLockDelayMinTicks)
                .setDefaultValue(3)
                .setTooltip(Component.literal("Fastest allowed pause after reaching the goal before mining is permitted (20 ticks = 1 second)."))
                .setSaveConsumer(v -> cfg.aimRequireLockDelayMinTicks = Math.max(0, v))
                .build());

            aim.addEntry(eb.startIntField(Component.literal("  Max Delay (ticks)"), cfg.aimRequireLockDelayMaxTicks)
                .setDefaultValue(12)
                .setTooltip(Component.literal("Slowest allowed pause after reaching the goal before mining is permitted. A new random value between Min and Max is rolled each time the crosshair freshly enters the zone."))
                .setSaveConsumer(v -> cfg.aimRequireLockDelayMaxTicks = Math.max(0, v))
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("One-Shot Mode"), cfg.aimOnBedrockOnce)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Aim assist snaps to the nearest target block and auto-clears the lock once the crosshair arrives. Immediately picks the next target so you can mine block-to-block without the lock persisting."))
                .setSaveConsumer(v -> cfg.aimOnBedrockOnce = v)
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Bedrock Mode Speed"), cfg.aimBedrockSpeed)
                .setDefaultValue(0.8)
                .setTooltip(Component.literal("Lerp speed used in One-Shot on Bedrock mode (overrides normal Speed)."))
                .setSaveConsumer(v -> cfg.aimBedrockSpeed = Mth.clamp(v, 0.01, 1.0))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Bedrock Continuity"), cfg.aimBedrockContinuity)
                .setDefaultValue(1.5)
                .setTooltip(Component.literal("In One-Shot mode, how strongly to prefer the next target being near the block you just mined instead of jumping to any nearby block. 0 = pure nearest-to-eye, higher = stays local/natural."))
                .setSaveConsumer(v -> cfg.aimBedrockContinuity = Math.max(0, v))
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Interpolation"), cfg.aimInterpolation)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Velocity-based movement: accelerates toward the target then decelerates naturally. Smoother than the fixed-speed lerp."))
                .setSaveConsumer(v -> cfg.aimInterpolation = v)
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Interpolation Accel"), cfg.aimInterpolAccel)
                .setDefaultValue(0.15)
                .setTooltip(Component.literal("How much of the remaining error is added to velocity each tick. Higher = snappier."))
                .setSaveConsumer(v -> cfg.aimInterpolAccel = Mth.clamp(v, 0.01, 1.0))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Interpolation Friction"), cfg.aimInterpolFriction)
                .setDefaultValue(0.75)
                .setTooltip(Component.literal("Velocity is multiplied by this each tick. Lower = more drag / slower stop."))
                .setSaveConsumer(v -> cfg.aimInterpolFriction = Mth.clamp(v, 0.1, 0.99))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Target Smooth"), cfg.aimTargetSmooth)
                .setDefaultValue(0.3)
                .setTooltip(Component.literal("EMA factor applied to the target angle each tick before moving. Lower = smoother/slower tracking of a moving aim point, higher = more reactive."))
                .setSaveConsumer(v -> cfg.aimTargetSmooth = Mth.clamp(v, 0.01, 1.0))
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Humanize"), cfg.aimHumanize)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Ease-out curve + random speed/jitter to mimic natural movement."))
                .setSaveConsumer(v -> cfg.aimHumanize = v)
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Jitter (degrees)"), cfg.aimJitter)
                .setDefaultValue(0.04)
                .setTooltip(Component.literal("Max random angle noise per tick. 0 = none."))
                .setSaveConsumer(v -> cfg.aimJitter = Math.max(0, v))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Speed Variance"), cfg.aimSpeedVar)
                .setDefaultValue(0.2)
                .setTooltip(Component.literal("How much speed randomly varies each tick (±fraction)."))
                .setSaveConsumer(v -> cfg.aimSpeedVar = Mth.clamp(v, 0, 0.5))
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Distance-Based Speed"), cfg.aimSpeedDistanceScaling)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Real mouse flicks cover more angle per tick than small precision adjustments — scales effective speed between Near/Far Multiplier below based on how much angle is currently left to the target, layered on top of whatever Humanize's own per-tick ease-out/jitter already does."))
                .setSaveConsumer(v -> cfg.aimSpeedDistanceScaling = v)
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("  Near Multiplier"), cfg.aimSpeedNearMultiplier)
                .setDefaultValue(0.6)
                .setTooltip(Component.literal("Speed multiplier applied when very little angle remains to the target."))
                .setSaveConsumer(v -> cfg.aimSpeedNearMultiplier = Math.max(0.01, v))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("  Far Multiplier"), cfg.aimSpeedFarMultiplier)
                .setDefaultValue(1.4)
                .setTooltip(Component.literal("Speed multiplier applied at/beyond Far Distance below."))
                .setSaveConsumer(v -> cfg.aimSpeedFarMultiplier = Math.max(0.01, v))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("  Far Distance (degrees)"), cfg.aimSpeedFarDistance)
                .setDefaultValue(40.0)
                .setTooltip(Component.literal("Degrees of remaining angle at which Far Multiplier fully applies. Below this, speed interpolates linearly between Near and Far Multiplier based on how much angle is left."))
                .setSaveConsumer(v -> cfg.aimSpeedFarDistance = Math.max(1.0, v))
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("  Invert Near/Far"), cfg.aimSpeedInvertDistanceScaling)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Swaps which multiplier applies near vs far, in case the default direction (slower up close, faster from a distance) feels backwards for you — flip this instead of manually swapping the two numbers."))
                .setSaveConsumer(v -> cfg.aimSpeedInvertDistanceScaling = v)
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Aim for Center"), cfg.aimForCenter)
                .setDefaultValue(false)
                .setTooltip(Component.literal("After entering the dead-zone, continue slowly toward the exact face centre instead of stopping."))
                .setSaveConsumer(v -> cfg.aimForCenter = v)
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Center Speed"), cfg.aimCenterSpeed)
                .setDefaultValue(0.08)
                .setTooltip(Component.literal("Lerp factor used when centering inside the dead-zone (smaller = slower/smoother)."))
                .setSaveConsumer(v -> cfg.aimCenterSpeed = Mth.clamp(v, 0.01, 1.0))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Stop Margin (blocks)"), cfg.aimStopMargin)
                .setDefaultValue(0.35)
                .setTooltip(Component.literal("Half-size of the dead-zone square on the face. Stop correcting once the crosshair lands inside it."))
                .setSaveConsumer(v -> cfg.aimStopMargin = Mth.clamp(v, 0.05, 0.49))
                .build());

            aim.addEntry(eb.startDoubleField(Component.literal("Pick Randomness"), cfg.aimPickRandomness)
                .setDefaultValue(0.0)
                .setTooltip(Component.literal("Adds random noise to block selection score. 0 = always pick the best block, 1 = up to full-range noise (very random). Small values like 0.2 add slight unpredictability."))
                .setSaveConsumer(v -> cfg.aimPickRandomness = Mth.clamp(v, 0.0, 2.0))
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Show Visualizer"), cfg.aimVisualizerEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Draw the dead-zone square on the locked block face."))
                .setSaveConsumer(v -> cfg.aimVisualizerEnabled = v)
                .build());

            aim.addEntry(eb.startFloatField(Component.literal("Visualizer Line Width"), cfg.aimVisualizerLineWidth)
                .setDefaultValue(1.5f)
                .setTooltip(Component.literal("Thickness of the aim assist dead-zone visualizer lines."))
                .setSaveConsumer(v -> cfg.aimVisualizerLineWidth = Math.max(0.5f, v))
                .build());

            aim.addEntry(eb.startBooleanToggle(Component.literal("Visualizer-Only Mode"), cfg.aimVisualizerOnlyMode)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Downgrades Aim Assist (while its own Enabled toggle above is ON) to the same behavior as the standalone Mining Guide tab: still picks a target and shows the marker, but never touches your camera or cancels block-break progress. Equivalent to just using the Mining Guide tab instead, minus needing its own Enabled toggle — this one only matters while Aim Assist itself is on."))
                .setSaveConsumer(v -> cfg.aimVisualizerOnlyMode = v)
                .build());

            // ── Mining Guide ──────────────────────────────────────────────────
            // Deliberately minimal and fully separate from Aim Assist's own enable toggle/settings
            // above — this tab must never be able to move the camera. It reuses Aim Assist's target
            // scoring (Aim Targets above, Aim Blocks list) purely to pick where to draw the marker;
            // BlockAimAssist.onTick() hard-stops before any setYRot/setXRot call whenever real Aim
            // Assist is off, regardless of this toggle.
            ConfigCategory miningGuide = builder.getOrCreateCategory(Component.literal("Mining Guide"));

            miningGuide.addEntry(eb.startTextDescription(Component.literal(
                "A \"look here\" indicator, not an aim assist: draws the same visualizer square Aim " +
                "Assist uses on whichever block currently scores best (see Aim Targets and Aim Blocks " +
                "categories for what it looks for and how it's prioritized), but never touches your " +
                "camera and never cancels block-break progress — you still aim there yourself. " +
                "Works independently of Aim Assist's own Enabled toggle above; turning this on does " +
                "not enable any camera automation."))
                .build());

            miningGuide.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.miningGuideEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Shows the marker on the best target block. Purely visual — no camera movement, ever."))
                .setSaveConsumer(v -> cfg.miningGuideEnabled = v)
                .build());

            // ── Aim Targets ───────────────────────────────────────────────────
            ConfigCategory targets = builder.getOrCreateCategory(Component.literal("Aim Targets"));

            targets.addEntry(eb.startBooleanToggle(Component.literal("All Blocks"), cfg.aimTargetAll)
                .setDefaultValue(false)
                .setTooltip(Component.literal("When ON, snaps to any solid block (ignores all toggles below and the Aim Blocks list)."))
                .setSaveConsumer(v -> cfg.aimTargetAll = v)
                .build());

            targets.addEntry(eb.startBooleanToggle(Component.literal("Spawner"), cfg.aimTargetSpawner)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetSpawner = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Spawner Priority"), cfg.aimPrioritySpawner, 0, 10)
                .setDefaultValue(0).setTooltip(Component.literal("Higher = preferred over other blocks. 0 = no preference.")).setSaveConsumer(v -> cfg.aimPrioritySpawner = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Chest"), cfg.aimTargetChest)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetChest = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Chest Priority"), cfg.aimPriorityChest, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityChest = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Trapped Chest"), cfg.aimTargetTrappedChest)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetTrappedChest = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Trapped Chest Priority"), cfg.aimPriorityTrappedChest, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityTrappedChest = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Ender Chest"), cfg.aimTargetEnderChest)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetEnderChest = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Ender Chest Priority"), cfg.aimPriorityEnderChest, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityEnderChest = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Barrel"), cfg.aimTargetBarrel)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetBarrel = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Barrel Priority"), cfg.aimPriorityBarrel, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityBarrel = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Diamond Ore (+ Deepslate)"), cfg.aimTargetDiamond)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetDiamond = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Diamond Priority"), cfg.aimPriorityDiamond, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityDiamond = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Emerald Ore (+ Deepslate)"), cfg.aimTargetEmerald)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetEmerald = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Emerald Priority"), cfg.aimPriorityEmerald, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityEmerald = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Gold Ore (+ Deepslate)"), cfg.aimTargetGold)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetGold = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Gold Priority"), cfg.aimPriorityGold, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityGold = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Iron Ore (+ Deepslate)"), cfg.aimTargetIron)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetIron = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Iron Priority"), cfg.aimPriorityIron, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityIron = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Coal Ore (+ Deepslate)"), cfg.aimTargetCoal)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetCoal = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Coal Priority"), cfg.aimPriorityCoal, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityCoal = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Lapis Ore (+ Deepslate)"), cfg.aimTargetLapis)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetLapis = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Lapis Priority"), cfg.aimPriorityLapis, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityLapis = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Redstone Ore (+ Deepslate)"), cfg.aimTargetRedstone)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetRedstone = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Redstone Priority"), cfg.aimPriorityRedstone, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityRedstone = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Ancient Debris"), cfg.aimTargetAncientDebris)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetAncientDebris = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Ancient Debris Priority"), cfg.aimPriorityAncientDebris, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityAncientDebris = v).build());
            targets.addEntry(eb.startBooleanToggle(Component.literal("Obsidian / Crying Obsidian"), cfg.aimTargetObsidian)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetObsidian = v).build());
            targets.addEntry(eb.startIntSlider(Component.literal("  Obsidian Priority"), cfg.aimPriorityObsidian, 0, 10)
                .setDefaultValue(0).setSaveConsumer(v -> cfg.aimPriorityObsidian = v).build());

            // ── Aim Blocks ────────────────────────────────────────────────────
            ConfigCategory aimCat = builder.getOrCreateCategory(Component.literal("Aim Blocks"));

            aimCat.addEntry(eb.startStrList(Component.literal("Aim Blocks"), new java.util.ArrayList<>(cfg.aimBlocks))
                .setDefaultValue(new java.util.ArrayList<>())
                .setTooltip(Component.literal("Blocks for aim assist to target. One pattern per line.\n" +
                    "Optionally append a priority (0-10) — higher priority is preferred over closer blocks.\n" +
                    "Only used when 'All Blocks' is OFF in Aim Targets.\n" +
                    "Examples:\n" +
                    "  gemstone\n" +
                    "  minecraft:iron_ore 5\n" +
                    "  stained_glass"))
                .setSaveConsumer(v -> cfg.aimBlocks = new java.util.ArrayList<>(v))
                .build());

            return builder.build();
        };
    }
}

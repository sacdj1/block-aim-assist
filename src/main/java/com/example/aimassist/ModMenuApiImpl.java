package com.example.aimassist;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

public class ModMenuApiImpl implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> {
            AimAssistConfig cfg = AimAssistConfig.INSTANCE;

            ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Text.literal("Block Aim Assist"))
                .setSavingRunnable(AimAssistConfig::save);

            ConfigEntryBuilder eb = builder.entryBuilder();

            // ── Aim Assist ────────────────────────────────────────────────────
            ConfigCategory aim = builder.getOrCreateCategory(Text.literal("Aim Assist"));

            aim.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.aimEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Toggle aim assist (also F4 in-game)."))
                .setSaveConsumer(v -> cfg.aimEnabled = v)
                .build());

            aim.addEntry(eb.startDoubleField(Text.literal("Range"), cfg.aimRange)
                .setDefaultValue(4.5)
                .setTooltip(Text.literal("Max block distance to snap towards."))
                .setSaveConsumer(v -> cfg.aimRange = Math.max(1, v))
                .build());

            aim.addEntry(eb.startDoubleField(Text.literal("FOV (degrees)"), cfg.aimFov)
                .setDefaultValue(30.0)
                .setTooltip(Text.literal("Half-cone angle around crosshair — blocks outside are ignored."))
                .setSaveConsumer(v -> cfg.aimFov = MathHelper.clamp(v, 1, 90))
                .build());

            aim.addEntry(eb.startDoubleField(Text.literal("Speed"), cfg.aimSpeed)
                .setDefaultValue(0.35)
                .setTooltip(Text.literal("Lerp factor per tick (0.1 = slow, 0.35 = default, 0.8 = very fast)."))
                .setSaveConsumer(v -> cfg.aimSpeed = MathHelper.clamp(v, 0.01, 1.0))
                .build());

            aim.addEntry(eb.startBooleanToggle(Text.literal("Only When Breaking"), cfg.aimOnlyBreaking)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only assist while left-click (mining) is held."))
                .setSaveConsumer(v -> cfg.aimOnlyBreaking = v)
                .build());

            aim.addEntry(eb.startBooleanToggle(Text.literal("Only When Placing"), cfg.aimOnlyPlacing)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only assist while right-click (placing) is held."))
                .setSaveConsumer(v -> cfg.aimOnlyPlacing = v)
                .build());

            aim.addEntry(eb.startBooleanToggle(Text.literal("Only When Crouching"), cfg.aimOnlyCrouching)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only assist while sneaking (Shift)."))
                .setSaveConsumer(v -> cfg.aimOnlyCrouching = v)
                .build());

            aim.addEntry(eb.startBooleanToggle(Text.literal("Interpolation"), cfg.aimInterpolation)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Velocity-based movement: accelerates toward the target then decelerates naturally."))
                .setSaveConsumer(v -> cfg.aimInterpolation = v)
                .build());

            aim.addEntry(eb.startDoubleField(Text.literal("Interpolation Accel"), cfg.aimInterpolAccel)
                .setDefaultValue(0.15)
                .setTooltip(Text.literal("How much of the remaining error is added to velocity each tick. Higher = snappier."))
                .setSaveConsumer(v -> cfg.aimInterpolAccel = MathHelper.clamp(v, 0.01, 1.0))
                .build());

            aim.addEntry(eb.startDoubleField(Text.literal("Interpolation Friction"), cfg.aimInterpolFriction)
                .setDefaultValue(0.75)
                .setTooltip(Text.literal("Velocity is multiplied by this each tick. Lower = more drag / slower stop."))
                .setSaveConsumer(v -> cfg.aimInterpolFriction = MathHelper.clamp(v, 0.1, 0.99))
                .build());

            aim.addEntry(eb.startBooleanToggle(Text.literal("Humanize"), cfg.aimHumanize)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Ease-out curve + random speed/jitter to mimic natural movement."))
                .setSaveConsumer(v -> cfg.aimHumanize = v)
                .build());

            aim.addEntry(eb.startDoubleField(Text.literal("Jitter (degrees)"), cfg.aimJitter)
                .setDefaultValue(0.04)
                .setTooltip(Text.literal("Max random angle noise per tick. 0 = none."))
                .setSaveConsumer(v -> cfg.aimJitter = Math.max(0, v))
                .build());

            aim.addEntry(eb.startDoubleField(Text.literal("Speed Variance"), cfg.aimSpeedVar)
                .setDefaultValue(0.2)
                .setTooltip(Text.literal("How much speed randomly varies each tick (±fraction)."))
                .setSaveConsumer(v -> cfg.aimSpeedVar = MathHelper.clamp(v, 0, 0.5))
                .build());

            aim.addEntry(eb.startBooleanToggle(Text.literal("Aim for Center"), cfg.aimForCenter)
                .setDefaultValue(false)
                .setTooltip(Text.literal("After entering the dead-zone, continue slowly toward the exact face centre."))
                .setSaveConsumer(v -> cfg.aimForCenter = v)
                .build());

            aim.addEntry(eb.startDoubleField(Text.literal("Center Speed"), cfg.aimCenterSpeed)
                .setDefaultValue(0.08)
                .setTooltip(Text.literal("Lerp factor used when centering inside the dead-zone."))
                .setSaveConsumer(v -> cfg.aimCenterSpeed = MathHelper.clamp(v, 0.01, 1.0))
                .build());

            aim.addEntry(eb.startDoubleField(Text.literal("Stop Margin (blocks)"), cfg.aimStopMargin)
                .setDefaultValue(0.35)
                .setTooltip(Text.literal("Half-size of the dead-zone square. Stop correcting once inside it."))
                .setSaveConsumer(v -> cfg.aimStopMargin = MathHelper.clamp(v, 0.05, 0.49))
                .build());

            aim.addEntry(eb.startBooleanToggle(Text.literal("Show Visualizer"), cfg.aimVisualizerEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Draw the dead-zone square on the locked block face."))
                .setSaveConsumer(v -> cfg.aimVisualizerEnabled = v)
                .build());

            // ── Aim Targets ───────────────────────────────────────────────────
            ConfigCategory targets = builder.getOrCreateCategory(Text.literal("Aim Targets"));

            targets.addEntry(eb.startBooleanToggle(Text.literal("All Blocks"), cfg.aimTargetAll)
                .setDefaultValue(true)
                .setTooltip(Text.literal("When ON, snaps to any solid block (ignores all toggles below)."))
                .setSaveConsumer(v -> cfg.aimTargetAll = v)
                .build());

            targets.addEntry(eb.startBooleanToggle(Text.literal("Spawner"), cfg.aimTargetSpawner)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetSpawner = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Chest"), cfg.aimTargetChest)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetChest = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Trapped Chest"), cfg.aimTargetTrappedChest)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetTrappedChest = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Ender Chest"), cfg.aimTargetEnderChest)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetEnderChest = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Barrel"), cfg.aimTargetBarrel)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetBarrel = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Diamond Ore (+ Deepslate)"), cfg.aimTargetDiamond)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetDiamond = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Emerald Ore (+ Deepslate)"), cfg.aimTargetEmerald)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetEmerald = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Gold Ore (+ Deepslate)"), cfg.aimTargetGold)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetGold = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Iron Ore (+ Deepslate)"), cfg.aimTargetIron)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetIron = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Coal Ore (+ Deepslate)"), cfg.aimTargetCoal)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetCoal = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Lapis Ore (+ Deepslate)"), cfg.aimTargetLapis)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetLapis = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Redstone Ore (+ Deepslate)"), cfg.aimTargetRedstone)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetRedstone = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Ancient Debris"), cfg.aimTargetAncientDebris)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetAncientDebris = v).build());
            targets.addEntry(eb.startBooleanToggle(Text.literal("Obsidian / Crying Obsidian"), cfg.aimTargetObsidian)
                .setDefaultValue(false).setSaveConsumer(v -> cfg.aimTargetObsidian = v).build());

            targets.addEntry(eb.startBooleanToggle(Text.literal("Target Custom Blocks"), cfg.aimTargetCustom)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Aim at blocks from the Custom Blocks list below."))
                .setSaveConsumer(v -> cfg.aimTargetCustom = v)
                .build());

            targets.addEntry(eb.startStrList(Text.literal("Custom Block IDs"), new java.util.ArrayList<>(cfg.customAimBlocks))
                .setDefaultValue(new java.util.ArrayList<>())
                .setTooltip(Text.literal("Block IDs to aim at, e.g. minecraft:stone  Use + / − to add or remove entries."))
                .setSaveConsumer(v -> cfg.customAimBlocks = new java.util.ArrayList<>(v))
                .build());

            return builder.build();
        };
    }
}

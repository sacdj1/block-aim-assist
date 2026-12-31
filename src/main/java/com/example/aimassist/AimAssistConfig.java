package com.example.aimassist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

public class AimAssistConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("block-aim-assist.json");

    public static AimAssistConfig INSTANCE = new AimAssistConfig();

    // Aim Assist — general
    public boolean aimEnabled      = false;
    public double  aimRange        = 4.5;
    public double  aimFov          = 30.0;
    public double  aimSpeed        = 0.35;
    public boolean aimOnlyBreaking  = false;
    public boolean aimOnlyPlacing   = false;
    public boolean aimOnlyCrouching = false;
    public boolean aimOnBedrockOnce     = false; // one-shot: auto-clear lock when crosshair arrives, then re-acquire
    public double  aimBedrockSpeed      = 0.8;   // speed used in one-shot bedrock mode
    public double  aimBedrockContinuity = 1.5;   // one-shot mode: how strongly to prefer the next target being near the last one, so picks stay local instead of jumping around
    public boolean aimHumanize     = true;
    public double  aimJitter       = 0.04;
    public double  aimSpeedVar     = 0.2;
    // Distance-based speed scaling: real mouse flicks cover more angle per tick than small
    // precision adjustments — scales the effective speed between Near/Far multipliers based on how
    // much angle is currently left to the target, on top of whatever Humanize's own per-tick
    // ease-out/jitter already applies.
    public boolean aimSpeedDistanceScaling = false;
    public double  aimSpeedNearMultiplier  = 0.6;  // speed multiplier when very little angle remains
    public double  aimSpeedFarMultiplier   = 1.4;  // speed multiplier at/beyond Far Distance
    public double  aimSpeedFarDistance     = 40.0; // degrees of remaining angle at which Far Multiplier fully applies
    public boolean aimSpeedInvertDistanceScaling = false; // swap which multiplier applies near vs far, in case the default direction feels backwards
    public double  aimTargetSmooth      = 0.3;
    public boolean aimInterpolation     = false;
    public double  aimInterpolAccel     = 0.15;
    public double  aimInterpolFriction  = 0.75;
    public double  aimStopMargin        = 0.35;
    public boolean aimVisualizerEnabled  = true;
    public float   aimVisualizerLineWidth = 1.5f;
    // "Mini" aim assist mode: still picks a target and shows the visualizer square on the optimal
    // spot (same scoring/priority logic as normal Aim Assist), but never touches yaw/pitch or
    // cancels block-break progress — purely a "look here" indicator you aim at yourself. Forced on
    // automatically whenever Mining Guide is enabled while full Aim Assist is off (see below); this
    // flag lets it also be layered onto a normally-running Aim Assist via its own ModMenu toggle.
    public boolean aimVisualizerOnlyMode = false;
    // Mining Guide: a fully independent on/off for the visualizer-only behavior above, so it works
    // without turning on (or touching the toggle key/settings of) full Aim Assist at all. Reuses
    // Aim Assist's own target-picking (Aim Targets / Aim Blocks) and Visualizer Line Width — see the
    // "Mining Guide" ModMenu tab.
    public boolean miningGuideEnabled = false;
    public boolean aimForCenter         = false;
    public double  aimCenterSpeed       = 0.08;
    public double  aimPickRandomness    = 0.0;   // 0 = deterministic, 1 = up to aimRange of random score noise
    public boolean aimPauseMining       = false; // cancel block-break progress while moving to a target
    // "Require Reaching Goal To Mine": blocks mining entirely until the crosshair has been in the
    // stop zone for a randomized delay (Min-Max ticks), instead of an instant frame-perfect start
    // the moment it lands — works with both Aim Assist and standalone Mining Guide.
    public boolean aimRequireLockToMine        = false;
    public int     aimRequireLockDelayMinTicks = 3;
    public int     aimRequireLockDelayMaxTicks = 12;

    // Aim Assist — target blocks
    public boolean aimTargetAll          = false; // overrides all below when true
    public boolean aimTargetSpawner      = false;
    public boolean aimTargetChest        = false;
    public boolean aimTargetTrappedChest = false;
    public boolean aimTargetEnderChest   = false;
    public boolean aimTargetBarrel       = false;
    public boolean aimTargetDiamond      = false;
    public boolean aimTargetEmerald      = false;
    public boolean aimTargetGold         = false;
    public boolean aimTargetIron         = false;
    public boolean aimTargetCoal         = false;
    public boolean aimTargetLapis        = false;
    public boolean aimTargetRedstone     = false;
    public boolean aimTargetAncientDebris= false;
    public boolean aimTargetObsidian     = false;

    public int aimPrioritySpawner       = 0;
    public int aimPriorityChest         = 0;
    public int aimPriorityTrappedChest  = 0;
    public int aimPriorityEnderChest    = 0;
    public int aimPriorityBarrel        = 0;
    public int aimPriorityDiamond       = 0;
    public int aimPriorityEmerald       = 0;
    public int aimPriorityGold          = 0;
    public int aimPriorityIron          = 0;
    public int aimPriorityCoal          = 0;
    public int aimPriorityLapis         = 0;
    public int aimPriorityRedstone      = 0;
    public int aimPriorityAncientDebris = 0;
    public int aimPriorityObsidian      = 0;

    // Custom block list — pattern per line, optional trailing "priority" 0-10 (e.g. "iron_ore 5")
    public java.util.List<String> aimBlocks = new java.util.ArrayList<>();

    private static final java.util.Map<String, String> BLOCK_ALIASES = java.util.Map.of(
        "mithril_all", "mithril|gray_wool|cyan_terracotta|light_blue_wool",
        "mithril",     "mithril|gray_wool|cyan_terracotta|light_blue_wool",
        "titanium",    "polished_diorite"
    );

    /**
     * Matches a block against a pattern using registry ID, display name (translated name),
     * alias expansion, and | OR operator. Use this for all block matching that may involve
     * Hypixel-renamed blocks.
     */
    public static boolean matchesBlock(String actualId, String blockDisplayName, String pattern) {
        String key = pattern.contains(":") ? pattern.substring(pattern.indexOf(':') + 1) : pattern;
        String resolved = BLOCK_ALIASES.getOrDefault(key.toLowerCase(), pattern);
        if (resolved.contains("|")) {
            for (String sub : resolved.split("\\|"))
                if (matchesBlockSingle(actualId, blockDisplayName, sub.trim())) return true;
            return false;
        }
        return matchesBlockSingle(actualId, blockDisplayName, resolved);
    }

    private static boolean matchesBlockSingle(String actualId, String blockDisplayName, String pattern) {
        String lowerPat  = pattern.toLowerCase();
        String lowerName = lowerPat.replace('_', ' ');
        if (blockDisplayName.contains(lowerName)) return true;
        String fullPat = lowerPat.contains(":") ? lowerPat : "minecraft:" + lowerPat;
        if (actualId.toLowerCase().equals(fullPat)) return true;
        String path = fullPat.contains(":") ? fullPat.substring(fullPat.indexOf(':') + 1) : fullPat;
        return actualId.toLowerCase().endsWith("_" + path);
    }

    public static void load() {
        if (!Files.exists(PATH)) { save(); return; }
        try (Reader r = Files.newBufferedReader(PATH)) {
            INSTANCE = GSON.fromJson(r, AimAssistConfig.class);
            if (INSTANCE.aimBlocks == null)
                INSTANCE.aimBlocks = new java.util.ArrayList<>();
        } catch (IOException e) {
            System.err.println("[block-aim-assist] Failed to load config: " + e.getMessage());
        }
    }

    public static void save() {
        try (Writer w = Files.newBufferedWriter(PATH)) {
            GSON.toJson(INSTANCE, w);
        } catch (IOException e) {
            System.err.println("[block-aim-assist] Failed to save config: " + e.getMessage());
        }
    }
}

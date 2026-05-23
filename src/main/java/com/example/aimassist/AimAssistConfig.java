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

    // Block Aim Assist — general
    public boolean aimEnabled      = false;
    public double  aimRange        = 4.5;
    public double  aimFov          = 30.0;
    public double  aimSpeed        = 0.35;
    public boolean aimOnlyBreaking  = false;
    public boolean aimOnlyPlacing   = false;
    public boolean aimOnlyCrouching = false;
    public boolean aimHumanize     = true;
    public double  aimJitter       = 0.04;
    public double  aimSpeedVar     = 0.2;
    public double  aimTargetSmooth      = 0.3;
    public boolean aimInterpolation     = false;
    public double  aimInterpolAccel     = 0.15;
    public double  aimInterpolFriction  = 0.75;
    public double  aimStopMargin        = 0.35;
    public boolean aimVisualizerEnabled = true;
    public boolean aimForCenter         = false;
    public double  aimCenterSpeed       = 0.08;

    // Block Aim Assist — target blocks
    public boolean aimTargetAll          = true;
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

    // Custom block list
    public java.util.List<String> customAimBlocks = new java.util.ArrayList<>();
    public boolean aimTargetCustom = false;

    public static void load() {
        if (!Files.exists(PATH)) { save(); return; }
        try (Reader r = Files.newBufferedReader(PATH)) {
            INSTANCE = GSON.fromJson(r, AimAssistConfig.class);
            if (INSTANCE.customAimBlocks == null)
                INSTANCE.customAimBlocks = new java.util.ArrayList<>();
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

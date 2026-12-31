package com.example.aimassist;

import net.fabricmc.api.ClientModInitializer;

public class AimAssistClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AimAssistConfig.load();
        BlockAimAssist.init();
    }
}

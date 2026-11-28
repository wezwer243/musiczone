package com.gradientnick.musiczone.client.gui;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** ModMenu가 설치돼 있을 때만 로드된다 (fabric.mod.json 의 "modmenu" 엔트리포인트). */
public final class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return ZoneMusicScreen::new;
    }
}

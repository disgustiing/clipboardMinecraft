package com.example.chatcopy;

import net.minecraftforge.common.MinecraftForge;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;

/**
 * Chat Copy — копирование строк чата Minecraft 1.7.10 в буфер обмена Windows.
 * Зажми ЛКМ на чате и протяни: выделенные строки (целиком или частично) копируются.
 * Мод чисто клиентский: ничего не шлёт серверу, поэтому работает даже на серверах,
 * где мод не установлен.
 */
@Mod(modid = "chatcopy", name = "Chat Copy", version = "1.0.0", acceptedMinecraftVersions = "[1.7.10]")
public class ChatCopy {

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (!cpw.mods.fml.common.FMLCommonHandler.instance()
            .getSide()
            .isClient()) return; // на сервере ничего не делаем: мод чисто клиентский
        ChatSelectHandler handler = new ChatSelectHandler();
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(handler); // тики: опрос мыши
        MinecraftForge.EVENT_BUS.register(handler); // рисование выделения и подтверждения
    }
}

package com.example.chatcopy;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.input.Mouse;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Логика выделения ЦЕЛЫМИ строками: зажатая ЛКМ запоминает строку, во время тяги
 * подсвечиваются выделенные строки, на отпускании они (целиком, сверху вниз) уходят
 * в буфер обмена. Клик по строке без тяги = копирование этой строки целиком.
 *
 * Геометрия чата 1.7.10 (GuiNewChat.drawChat): строки рисуются снизу вверх от точки
 * (2, scaledHeight - 28), высота строки 9 * chatScale, список ВСЕХ строк — field_146253_i
 * (открыт через access transformer), индекс 0 = самая свежая (нижняя) строка,
 * видимые строки = field_146253_i[scroll .. scroll + видимых - 1].
 *
 * ВАЖНО: класс обязан быть public — FML генерирует ASMEventHandler-обёртку в своём
 * пакете, и package-private класс для неё недоступен (IllegalAccessError при краше).
 */
public final class ChatSelectHandler {

    private static final int LINE_HEIGHT = 9;
    /** Цвет подсветки выделения (полупрозрачный синий). */
    private static final int HIGHLIGHT = 0x802578A5;
    /** Сколько секунд показывать подтверждение копирования. */
    private static final long CONFIRM_MS = 1500;

    private boolean dragging;
    /** Абсолютные индексы строк в field_146253_i: якорь (где нажали) и текущая точка. */
    private int anchorLine = -1;
    private int currentLine = -1;
    private boolean valid;
    private String copied = "";
    private long copiedUntil;

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !Mouse.isCreated()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.ingameGUI == null) return;
        GuiNewChat chat = mc.ingameGUI.getChatGUI();
        if (chat == null) return;

        if (!chat.getChatOpen()) {
            valid = false;
            if (!dragging) return; // чат закрыт и мы ничего не тянули
            dragging = false;
            return; // тянуть можно только в открытом чате
        }

        boolean pressed = Mouse.isButtonDown(0);
        if (pressed && !dragging) {
            int line = hitTest(mc, chat);
            if (line >= 0) {
                dragging = true;
                valid = true;
                anchorLine = currentLine = line;
            }
        } else if (pressed && dragging) {
            int line = hitTest(mc, chat);
            if (line >= 0) currentLine = line;
        } else if (!pressed && dragging) {
            dragging = false;
            if (valid) {
                String text = buildSelection(chat);
                if (!text.trim()
                    .isEmpty()) {
                    GuiScreen.setClipboardString(text);
                    copied = text;
                    copiedUntil = System.currentTimeMillis() + CONFIRM_MS;
                }
            }
            valid = false;
        }
    }

    /**
     * Абсолютный индекс строки чата под курсором; -1 — курсор вне области чата.
     */
    private int hitTest(Minecraft mc, GuiNewChat chat) {
        List lines = chat.field_146253_i;
        if (lines == null || lines.isEmpty()) return -1;

        ScaledResolution sr = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int w = sr.getScaledWidth();
        int h = sr.getScaledHeight();
        int mx = Mouse.getX() * w / mc.displayWidth;
        int my = h - Mouse.getY() * h / mc.displayHeight - 1;

        float scale = chat.func_146244_h();
        float bottom = h - 28; // нижний край самой первой (свежей) строки
        int scroll = chat.field_146250_j;
        int visible = chat.func_146232_i();

        if (my > bottom + 2 || mx < 0 || mx > 2 + chat.func_146228_f() + 6) return -1;
        int j1 = (int) Math.floor((bottom - my) / (LINE_HEIGHT * scale));
        if (j1 < 0 || j1 >= visible) return -1;

        int abs = scroll + j1;
        if (abs < 0 || abs >= lines.size()) return -1;
        return abs;
    }

    /** Выделенный текст: целые строки от верхней (старее) к нижней, через \n. */
    private String buildSelection(GuiNewChat chat) {
        List lines = chat.field_146253_i;
        if (!valid || anchorLine < 0 || currentLine < 0 || lines == null || lines.isEmpty()) return "";
        int scroll = chat.field_146250_j;
        int size = lines.size();
        int absA = clamp(anchorLine, scroll, size - 1);
        int absB = clamp(currentLine, scroll, size - 1);

        // Верхняя строка (старее, больше индекс) идёт первой — читается сверху вниз.
        int topAbs = Math.max(absA, absB);
        int botAbs = Math.min(absA, absB);

        StringBuilder sb = new StringBuilder();
        for (int abs = topAbs; abs >= botAbs; abs--) {
            sb.append(plain((ChatLine) lines.get(abs)));
            if (abs > botAbs) sb.append('\n');
        }
        return sb.toString();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(v, max));
    }

    /** Текст строки без цветовых кодов — именно его кладём в буфер обмена. */
    private static String plain(ChatLine line) {
        String formatted = line.func_151461_a()
            .getFormattedText();
        return EnumChatFormatting.getTextWithoutFormattingCodes(formatted);
    }

    // ---------------- рисование ----------------

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post e) {
        if (e.type != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.ingameGUI == null || mc.fontRenderer == null) return;
        GuiNewChat chat = mc.ingameGUI.getChatGUI();
        ScaledResolution sr = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int h = sr.getScaledHeight();

        // Подтверждение копирования показываем и после закрытия чата
        if (System.currentTimeMillis() < copiedUntil && copied != null) {
            String preview = copied.replace("\n", " ¶ ");
            if (preview.length() > 80) preview = preview.substring(0, 80) + "...";
            String s = "Скопировано: " + preview;
            int y = h - 50;
            Gui.drawRect(1, y - 2, 5 + mc.fontRenderer.getStringWidth(s), y + 8, 0xC0101010);
            mc.fontRenderer.drawStringWithShadow(s, 3, y, 0xFFFFFF);
        }

        if (!dragging || !valid || !chat.getChatOpen()) return;

        List lines = chat.field_146253_i;
        if (lines == null || lines.isEmpty()) return;
        float scale = chat.func_146244_h();
        float bottom = h - 28;
        int scroll = chat.field_146250_j;
        int visible = chat.func_146232_i();

        int absA = clamp(anchorLine, scroll, lines.size() - 1);
        int absB = clamp(currentLine, scroll, lines.size() - 1);
        int topAbs = Math.max(absA, absB);
        int botAbs = Math.min(absA, absB);

        // Подсветка целых строк: прямоугольник во всю ширину чата на каждой выделенной строке.
        int chatWidth = 2 + chat.func_146228_f() + 6;
        for (int abs = topAbs; abs >= botAbs; abs--) {
            int j1 = abs - scroll;
            if (j1 < 0 || j1 >= visible) continue;

            int y1 = (int) (bottom - LINE_HEIGHT * scale * (j1 + 1)); // верх строки
            int y2 = (int) (bottom - LINE_HEIGHT * scale * j1); // низ строки
            Gui.drawRect(0, y1, chatWidth, y2, HIGHLIGHT);
        }
    }
}

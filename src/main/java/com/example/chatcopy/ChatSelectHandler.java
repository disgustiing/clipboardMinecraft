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
 * Логика выделения: зажатая ЛКМ запоминает стартовую строку/символ, во время тяги рисуется
 * подсветка, на отпускании выделенный текст уходит в буфер обмена.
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
    /** Абсолютный индекс строки в field_146253_i + позиция символа: якорь и текущая точка. */
    private int anchorLine = -1;
    private int anchorChar;
    private int currentLine = -1;
    private int currentChar;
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
            int[] hit = hitTest(mc, chat);
            if (hit != null) {
                dragging = true;
                valid = true;
                anchorLine = currentLine = hit[0];
                anchorChar = currentChar = hit[1];
            }
        } else if (pressed && dragging) {
            int[] hit = hitTest(mc, chat);
            if (hit != null) {
                currentLine = hit[0];
                currentChar = hit[1];
            }
        } else if (!pressed && dragging) {
            dragging = false;
            if (valid) {
                String text = buildSelection(mc, chat);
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
     * Строка чата под курсором: {абсолютный индекс строки, индекс символа, mx, my}.
     * null — курсор вне области чата.
     */
    private int[] hitTest(Minecraft mc, GuiNewChat chat) {
        List lines = chat.field_146253_i;
        if (lines == null || lines.isEmpty()) return null;

        ScaledResolution sr = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int w = sr.getScaledWidth();
        int h = sr.getScaledHeight();
        int mx = Mouse.getX() * w / mc.displayWidth;
        int my = h - Mouse.getY() * h / mc.displayHeight - 1;

        float scale = chat.func_146244_h();
        float bottom = h - 28; // нижний край самой первой (свежей) строки
        int scroll = chat.field_146250_j;
        int visible = chat.func_146232_i();

        if (my > bottom + 2 || mx < 0 || mx > 2 + chat.func_146228_f() + 6) return null;
        int j1 = (int) Math.floor((bottom - my) / (LINE_HEIGHT * scale));
        if (j1 < 0 || j1 >= visible) return null;

        int abs = scroll + j1;
        if (abs < 0 || abs >= lines.size()) return null;

        ChatLine line = (ChatLine) lines.get(abs);
        String text = line.func_151461_a()
            .getFormattedText();
        float localX = (mx - 2) / scale;
        int ci = 0;
        for (int i = 1; i <= text.length(); i++) {
            if (mc.fontRenderer.getStringWidth(text.substring(0, i)) <= localX) ci = i;
            else break;
        }
        return new int[] { abs, ci, mx, my };
    }

    /** Собирает выделенный текст: частичные строки учитываются по позиции символа. */
    private String buildSelection(Minecraft mc, GuiNewChat chat) {
        List lines = chat.field_146253_i;
        if (!valid || anchorLine < 0 || currentLine < 0 || lines == null || lines.isEmpty()) return "";
        int scroll = chat.field_146250_j;
        int size = lines.size();
        int absA = clamp(anchorLine, scroll, size - 1);
        int absB = clamp(currentLine, scroll, size - 1);

        // Верхняя строка (старее, больше индекс) идёт первой — читается сверху вниз.
        // Верхней строке соответствует та из двух точек, у которой индекс строки больше.
        int topAbs = Math.max(absA, absB);
        int botAbs = Math.min(absA, absB);
        int topChar = absA >= absB ? anchorChar : currentChar;
        int botChar = absA >= absB ? currentChar : anchorChar;

        StringBuilder sb = new StringBuilder();
        for (int abs = topAbs; abs >= botAbs; abs--) {
            String text = plain((ChatLine) lines.get(abs));
            if (abs == topAbs) text = text.substring(Math.min(topChar, text.length()));
            else if (abs == botAbs) text = text.substring(0, Math.min(botChar, text.length()));
            sb.append(text);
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
        int topChar = absA >= absB ? anchorChar : currentChar;
        int botChar = absA >= absB ? currentChar : anchorChar;

        for (int abs = topAbs; abs >= botAbs; abs--) {
            int j1 = abs - scroll;
            if (j1 < 0 || j1 >= visible) continue;

            ChatLine line = (ChatLine) lines.get(abs);
            String text = line.func_151461_a()
                .getFormattedText();
            float lineX1 = 2;
            float lineX2 = 2 + mc.fontRenderer.getStringWidth(text) * scale;
            if (abs == topAbs) lineX1 = 2
                + mc.fontRenderer.getStringWidth(text.substring(0, Math.min(topChar, text.length()))) * scale;
            if (abs == botAbs) lineX2 = 2
                + mc.fontRenderer.getStringWidth(text.substring(0, Math.min(botChar, text.length()))) * scale;
            if (lineX2 < lineX1) {
                float t = lineX1;
                lineX1 = lineX2;
                lineX2 = t;
            }

            int y1 = (int) (bottom - LINE_HEIGHT * scale * (j1 + 1)); // верх строки
            int y2 = (int) (bottom - LINE_HEIGHT * scale * j1); // низ строки
            Gui.drawRect((int) lineX1 - 1, y1, (int) lineX2 + 1, y2, HIGHLIGHT);
        }
    }
}

package dev.pocketcall.client;

import net.minecraft.client.gui.GuiGraphics;

/** Crisp 9x9 pixel icons (no font glyphs), drawn at any size in a solid colour for high contrast. */
final class Icons {
    private Icons() {}

    static final String[] PHONE = {
            ".##......", "###......", "###......", ".##......", "..##.....", "...##..##", "....#####", ".....####", "......##."};
    static final String[] MESSAGE = {
            ".........", "#########", "##.....##", "#.#...#.#", "#..#.#..#", "#...#...#", "#.......#", "#########", "........."};
    static final String[] GEAR = {
            "....#....", ".#.###.#.", "..#####..", ".##...##.", "###...###", ".##...##.", "..#####..", ".#.###.#.", "....#...."};
    static final String[] CLOSE = {
            "##.....##", "###...###", ".###.###.", "..#####..", "...###...", "..#####..", ".###.###.", "###...###", "##.....##"};
    static final String[] CAMERA = {
            ".........", "######...", "######.##", "#########", "#########", "######.##", "######...", ".........", "........."};
    static final String[] FLIP = {
            "..####...", ".#....#..", "#......#.", "#.....###", "#......#.", ".#.......", "..####...", ".........", "........."};
    static final String[] HOME = {
            "....#....", "...###...", "..#####..", ".#######.", "#########", ".##...##.", ".##...##.", ".##...##.", ".#######."};
    static final String[] SEND = {
            "....#....", "...###...", "..#####..", ".#######.", "...###...", "...###...", "...###...", "...###...", "........."};

    static final String[] STAR = {
            "....#....", "....#....", "...###...", "#########", ".#######.", "..#####..", "..##.##..", ".##...##.", ".#.....#."};
    static final String[] MIC = {
            "...###...", "...###...", "...###...", "...###...", ".#.###.#.", ".#.....#.", "..#####..", "....#....", "..#####.."};
    static final String[] MIC_OFF = {
            "#..###...", ".#.###...", "..####...", "...###...", ".#.####..", ".#....##.", "..#####.#", "....#....", "..#####.."};
    static final String[] INFO = {
            "..#####..", ".##...##.", "##..#..##", "#.......#", "#...#...#", "#...#...#", "##..#..##", ".##...##.", "..#####.."};

    /** Maps the glyph characters used by the UI code to icons; null = draw the text as-is. */
    static String[] of(String glyph) {
        return switch (glyph) {
            case "\u260E" -> PHONE;
            case "\u2709" -> MESSAGE;
            case "\u2699" -> GEAR;
            case "\u2715" -> CLOSE;
            case "\u25A3" -> CAMERA;
            case "\u21BB" -> FLIP;
            case "\u2302" -> HOME;
            case "\u2191" -> SEND;
            case "\u2605" -> STAR;
            case "\u25CE" -> MIC;
            case "\u2298" -> MIC_OFF;
            case "\u24D8" -> INFO;
            default -> null;
        };
    }

    static void draw(GuiGraphics g, String[] bmp, float cx, float cy, float size, int color) {
        if (bmp == null) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx - size / 2f, cy - size / 2f);
        pose.scale(size / 9f, size / 9f);
        for (int y = 0; y < 9; y++)
            for (int x = 0; x < 9; x++)
                if (bmp[y].charAt(x) == '#') g.fill(x, y, x + 1, y + 1, color);
        pose.popMatrix();
    }
}

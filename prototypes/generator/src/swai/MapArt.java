package swai;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/** План сверху. Декор использует отдельную последовательность и не меняет карту. */
final class MapArt {
    static final int TILE = 12;
    private final char[][] cells;
    private final long seed;
    private final long left, top;
    private final Random decor = new Random(0);
    private final Graphics2D g;

    static BufferedImage render(char[][] cells, long seed, boolean summer, int centerX, int centerZ) {
        BufferedImage image = new BufferedImage(cells[0].length * TILE, cells.length * TILE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            new MapArt(cells, seed, centerX, centerZ, graphics).draw(summer);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private MapArt(char[][] cells, long seed, int centerX, int centerZ, Graphics2D graphics) {
        this.cells = cells;
        this.seed = seed;
        int radius = cells.length / World.SIZE / 2;
        this.left = ((long) centerX - radius) * World.SIZE;
        this.top = ((long) centerZ - radius) * World.SIZE;
        this.g = graphics;
    }

    private char at(int x, int z) {
        return z < 0 || z >= cells.length || x < 0 || x >= cells[z].length ? ' ' : cells[z][x];
    }

    private void rect(int x, int y, int w, int h, int rgb) {
        g.setColor(new Color(rgb));
        g.fillRect(x, y, w, h);
    }

    private void draw(boolean summer) {
        // Сперва поверхность, затем свет и падающие тени, сверху объёмные объекты.
        for (int pass = 0; pass < 3; pass++) {
            for (int z = 0; z < cells.length; z++) {
                for (int x = 0; x < cells[z].length; x++) {
                    // При сдвиге окна дом сохраняет цвет, а газон и ковёр — фактуру.
                    if (pass != 1) decor.setSeed(World.mix(seed ^ World.mix(left+x) ^ (top+z) ^ ((long) pass << 49)));
                    char tile = cells[z][x];
                    int u = x * TILE, v = z * TILE;
                    if (pass == 0) {
                        if (summer) ground(x, z, u, v, tile);
                        else if (tile != '#' && tile != 'p') carpet(u, v, tile);
                    } else if (pass == 1) {
                        if (tile == 'l') light(u, v);
                        if ("#pth".indexOf(tile) >= 0) {
                            int offset = tile == 'h' ? 7 : 3;
                            g.setColor(new Color(53, 33, 45, 78));
                            g.fillRect(u + offset, v + offset, TILE, TILE);
                        }
                    } else if (summer) {
                        if (tile == 'h' && at(x - 1, z) != 'h' && at(x, z - 1) != 'h') {
                            house(x, z, u, v);
                        }
                        if (tile == '#' || tile == 't') foliage(u, v, tile == 't');
                    } else if (tile == '#' || tile == 'p') {
                        wall(x, z, u, v, tile);
                    }
                }
            }
        }
    }

    private void flecks(int u, int v, int rgb) {
        for (int i = 0; i < 6; i++) {
            rect(u + decor.nextInt(11), v + decor.nextInt(12), 1 + i % 2, 1, rgb);
        }
    }

    private void carpet(int u, int v, char tile) {
        rect(u, v, 12, 12, 0xe5be61 + decor.nextInt(5) * 0x010201);
        flecks(u, v, 0xdab65c);
        if (tile == 'w') {
            rect(u + 1, v + 4, 9, 5, 0xc09d58);
            rect(u + 3, v + 2, 5, 8, 0xc09d58);
            rect(u + 4, v + 4, 3, 1, 0xffdb81);
            rect(u + 7, v + 7, 2, 1, 0xeec172);
        }
    }

    private void light(int u, int v) {
        g.setColor(new Color(255, 255, 184, 47));
        for (int r = 23; r >= 3; r -= 4) {
            g.fillOval(u + 6 - r, v + 6 - r, r * 2, r * 2);
        }
        rect(u + 1, v + 4, 10, 4, 0xffec93);
        rect(u + 2, v + 4, 8, 1, 0xfffff5);
        rect(u + 2, v + 6, 8, 1, 0xfffff5);
    }

    private void wall(int x, int z, int u, int v, char tile) {
        int left = u + (at(x - 1, z) == tile ? 0 : 2);
        int top = v + (at(x, z - 1) == tile ? 0 : 2);
        int right = u + (at(x + 1, z) == tile ? 12 : 10);
        int bottom = v + (at(x, z + 1) == tile ? 12 : 9);
        rect(u, v, 12, 12, 0x362429);
        rect(left, top, right - left, bottom - top, 0x845136);
        if (top > v) rect(left, top, right - left, 1, 0xc38749);
        if (left > u) rect(left, top, 1, bottom - top, 0xa76a3c);
        if (tile == 'p') rect(u + 4, v + 4, 4, 3, 0xe4a650);
    }

    private void ground(int x, int z, int u, int v, char tile) {
        switch (tile) {
            case '=' -> {
                rect(u, v, 12, 12, 0x706875);
                flecks(u, v, 0x7c727b);
                boolean north = at(x, z - 1) == '=', south = at(x, z + 1) == '=';
                boolean west = at(x - 1, z) == '=', east = at(x + 1, z) == '=';
                // На срезе карты дорога продолжается в следующем участке.
                if (!north && z > 0) rect(u, v, 12, 2, 0x4d485b);
                if (!south && z < cells.length - 1) rect(u, v + 10, 12, 2, 0x4d485b);
                if (!west && x > 0) rect(u, v, 2, 12, 0x4d485b);
                if (!east && x < cells[z].length - 1) rect(u + 10, v, 2, 12, 0x4d485b);
                if (north && south && west && east) {
                    if (at(x, z - 2) != '=' && at(x, z + 2) != '=') rect(u + 2, v + 5, 7, 2, 0xffdc96);
                    if (at(x - 2, z) != '=' && at(x + 2, z) != '=') rect(u + 5, v + 2, 2, 7, 0xffdc96);
                }
            }
            case '+' -> {
                rect(u, v, 12, 12, 0xd0b492);
                rect(u, v, 11, 11, 0xf1dcb0);
            }
            case 's' -> {
                rect(u, v, 12, 12, 0xf7cb7b);
                flecks(u, v, 0xe7af6d);
            }
            case 'd', 'b' -> {
                rect(u, v, 12, 12, 0x72413b);
                for (int i = 1; i <= 10; i += 3) rect(u + 1, v + i, 10, 2, 0xe99955);
                if (tile == 'b') {
                    rect(u + 1, v + 2, 1, 8, 0x4e3540);
                    rect(u + 10, v + 2, 1, 8, 0x4e3540);
                }
            }
            default -> {
                rect(u, v, 12, 12, (x / 2 % 2 == 0) ? 0xb4c76a : 0xacbf64);
                flecks(u, v, 0x95b55a);
                if (decor.nextInt(14) == 0) {
                    rect(u + 2, v + 5, 2, 2, 0xfff3bb);
                    rect(u + 6, v + 3, 2, 2, 0xffce65);
                    rect(u + 7, v + 8, 2, 2, 0xffefb5);
                }
            }
        }
    }

    private void foliage(int u, int v, boolean tree) {
        if (tree) {
            rect(u + 2, v, 8, 12, 0x285548);
            rect(u, v + 2, 12, 8, 0x285548);
            rect(u + 2, v + 1, 7, 9, 0x407248);
            rect(u + 1, v + 3, 9, 5, 0x407248);
            rect(u + 2, v + 2, 6, 4, 0x6c9544);
        } else {
            rect(u, v, 12, 12, 0x275449);
            rect(u, v, 11, 10, 0x3b6847);
        }
        for (int i = 0; i < 9; i++) {
            rect(u + 1 + decor.nextInt(8), v + 1 + decor.nextInt(7), 2, 2,
                    decor.nextBoolean() ? 0x549049 : 0x6c9845);
        }
        rect(u + 2, v + 2, 3, 2, tree ? 0xc6c453 : 0x809e40);
    }

    // Скат на солнце, скат в тени и конёк у каждого прямоугольного дома.
    private static final int[][] ROOFS = {
            {0xe7875e, 0xa54a44, 0xffbd75}, {0x839caa, 0x535973, 0xb1c1b5},
            {0xe5aa5e, 0xa4684c, 0xffde94}, {0xbd6971, 0x883d56, 0xf69679}
    };

    private void house(int x, int z, int u, int v) {
        int w = 0, h = 0;
        while (at(x + w, z) == 'h') w++;
        while (at(x, z + h) == 'h') h++;
        int width = w * TILE, height = h * TILE;
        int[] palette = ROOFS[decor.nextInt(ROOFS.length)];
        rect(u, v, width, height, 0x503440);
        int ridge = Math.min(height / 2, width / 3);
        for (int row = 2; row < height - 3; row++) {
            int inset = 2 + Math.min(row, height - row) * (ridge - 2) / (height / 2);
            int rgb = row < height / 2 ? palette[0] : palette[1];
            rect(u + 2, v + row, width - 4, 1, palette[1]);
            rect(u + 2, v + row, inset, 1, palette[0]);
            rect(u + inset, v + row, width - inset * 2, 1, rgb);
            rect(u + inset, v + row, 1, 1, palette[2]);
            rect(u + width - inset, v + row, 1, 1, 0x673f4c);
        }
        g.setColor(new Color(76, 37, 46, 42));
        for (int i = 5; i < height - 3; i += 5) g.fillRect(u + 2, v + i, width - 4, 1);
        rect(u + ridge, v + height / 2 - 1, width - ridge * 2, 2, palette[2]);
        rect(u + 2, v + 2, width - 4, 2, palette[2]);
        int chimney = u + (decor.nextBoolean() ? 9 : width - 19);
        rect(chimney + 2, v + 11, 10, 10, 0x683f4c);
        rect(chimney, v + 8, 9, 9, 0xffdfa1);
        rect(chimney + 2, v + 10, 5, 5, 0x4f3841);
    }
}

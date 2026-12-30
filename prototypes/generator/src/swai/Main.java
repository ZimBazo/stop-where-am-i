package swai;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.StringJoiner;
import java.util.Locale;
import javax.imageio.ImageIO;

/** Генерация без сервера, сети и сторонних библиотек. */
public final class Main {
    public static void main(String[] args) throws IOException {
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.println("Запуск: ./run.sh [сид [X Z [радиус]]]. По умолчанию 1847 0 0 1.");
            return;
        }
        try {
            if (args.length == 2 || args.length > 4) throw new IllegalArgumentException();
            long seed = args.length > 0 ? Long.parseLong(args[0]) : 1847;
            int x = args.length > 1 ? Integer.parseInt(args[1]) : 0;
            int z = args.length > 2 ? Integer.parseInt(args[2]) : 0;
            int radius = args.length > 3 ? Integer.parseInt(args[3]) : 1;
            if (radius < 0 || radius > 2 || Math.abs((long)x) > Integer.MAX_VALUE - 3
                    || Math.abs((long)z) > Integer.MAX_VALUE - 3) throw new IllegalArgumentException();
            export(seed, x, z, radius);
        } catch (IllegalArgumentException invalid) {
            System.err.println("Запуск: ./run.sh [сид [X Z [радиус]]]. Сид — целое Java long, "
                    + "X и Z — номера участков от −2147483644 до 2147483644, радиус 0, 1 или 2.");
            System.exit(2);
        }
    }

    private static void export(long seed, int x, int z, int radius) throws IOException {
        Path out = Path.of("out", seed + "_" + x + "_" + z + "_" + radius);
        Files.createDirectories(out);
        String template = Files.readString(Path.of("viewer.html"));
        StringJoiner maps = new StringJoiner(",", "[", "]");
        System.out.printf("Сид %d · центр (%d, %d) · радиус %d%n", seed, x, z, radius);
        for (boolean summer : new boolean[]{false, true}) {
            String name = summer ? "Последний день лета" : "Уровень 0";
            char[][] cells = new World(seed, summer).window(x, z, radius);
            Survey survey = new Survey(cells, summer);
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(MapArt.render(cells, seed, summer, x, z), "png", bytes);
            byte[] png = bytes.toByteArray();
            Files.write(out.resolve(summer ? "summer.png" : "lobby.png"), png);
            maps.add(mapData(name, survey, png));
            System.out.printf("%s · %d × %d · доступно %d клеток%n", name,
                    cells.length, cells.length, survey.reachable);
            for (var goal : survey.goals) {
                System.out.printf("  %s · шагов от старта %d%n", goal.name(), goal.path().size() - 1);
            }
        }
        // Сид хранится строкой, чтобы в браузере не терялись младшие биты long.
        String data = String.format(Locale.ROOT, """
                {"seed":"%d","x":%d,"z":%d,"size":%d,"blocked":"%s","maps":%s}
                """, seed, x, z, World.SIZE, World.BLOCKED, maps);
        Path index = out.resolve("index.html");
        Files.writeString(index, template.replace("__ATLAS_DATA__", data));
        System.out.println(index.toAbsolutePath());
    }

    // Строки имён и алфавит клеток заданы в коде. Внешние строки в HTML не попадают.
    private static String mapData(String name, Survey s, byte[] png) {
        var rows = new StringJoiner(",", "[", "]");
        for (char[] row : s.cells) rows.add("\"" + new String(row) + "\"");
        var goals = new StringJoiner(",", "[", "]");
        for (var goal : s.goals) {
            var path = new StringJoiner(",", "[", "]");
            for (var point : goal.path()) path.add(pair(point));
            goals.add("{\"name\":\"" + goal.name() + "\",\"path\":" + path + "}");
        }
        return """
                {"name":"%s","image":"data:image/png;base64,%s","rows":%s,"start":%s,"goals":%s}
                """.formatted(name, Base64.getEncoder().encodeToString(png), rows, pair(s.start), goals);
    }

    private static String pair(Survey.Point p) {
        return "[" + p.x() + "," + p.z() + "]";
    }
}

package swai;

/** Собирает окно прототипа из независимых участков выбранной локации. */
record World(long seed, boolean summer) {
    static final int SIZE = RegionGenerator.SIZE;
    static final String BLOCKED = "#pthb";
    private static final RegionGenerator SUBURB = new RegionGenerator(
            0x68cc58f4082b9143L, 13, new RegionGenerator.Gaps('g', 8, 24, 3, 7), Suburb::build);

    static long mix(long x) {
        return RegionGenerator.mix(x);
    }

    char[][] region(int x, int z) {
        return summer ? SUBURB.region(seed, x, z) : Lobby.region(seed, x, z);
    }

    char[][] window(int x, int z, int radius) {
        if (radius < 0 || radius > 2) throw new IllegalArgumentException("Радиус от 0 до 2");
        int count = 2 * radius + 1;
        char[][] result = new char[count * SIZE][count * SIZE];
        for (int dz = 0; dz < count; dz++) {
            for (int dx = 0; dx < count; dx++) {
                char[][] part = region(x + dx - radius, z + dz - radius);
                for (int i = 0; i < SIZE; i++) {
                    System.arraycopy(part[i], 0, result[dz * SIZE + i], dx * SIZE, SIZE);
                }
            }
        }
        return result;
    }

    static boolean open(char tile) {
        return BLOCKED.indexOf(tile) < 0;
    }
}

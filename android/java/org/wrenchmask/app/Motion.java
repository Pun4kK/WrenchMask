package org.wrenchmask.app;

import java.util.ArrayList;
import java.util.List;

/** Brief changes to a few pixels along the artwork contour. */
public final class Motion {
    private Motion() {}

    public static boolean[] shift(boolean[] image, int strength, int phase) {
        if (image.length != Protocol.W * Protocol.H || strength < 1 || strength > 2) {
            throw new IllegalArgumentException("36x12 image and strength 1..2 required");
        }
        boolean[] result = image.clone();
        List<Integer> contour = new ArrayList<>();
        for (int i = 0; i < image.length; i++) {
            if (!image[i]) continue;
            int x = i % Protocol.W, y = i / Protocol.W;
            if (x == 0 || x == Protocol.W - 1 || y == 0 || y == Protocol.H - 1
                    || !image[i - 1] || !image[i + 1]
                    || !image[i - Protocol.W] || !image[i + Protocol.W]) {
                contour.add(i);
            }
        }
        // Keep tiny drawings recognizable.
        if (contour.size() < 8) return result;
        int count = strength == 1 ? 2 : 4;
        int start = (int) Math.floorMod((long) phase * 17, (long) contour.size());
        for (int n = 0; n < count; n++) {
            int anchor = contour.get((start + n * contour.size() / count) % contour.size());
            if ((n & 1) == 0) {
                int x = anchor % Protocol.W, y = anchor / Protocol.W;
                int[][] directions = {{1, 0}, {0, -1}, {-1, 0}, {0, 1}};
                for (int attempt = 0; attempt < 4; attempt++) {
                    int[] direction = directions[Math.floorMod(phase + n + attempt, 4)];
                    int nx = x + direction[0], ny = y + direction[1];
                    if (nx < 0 || nx >= Protocol.W || ny < 0 || ny >= Protocol.H) continue;
                    int adjacent = ny * Protocol.W + nx;
                    if (!image[adjacent] && !result[adjacent]) {
                        result[adjacent] = true;
                        break;
                    }
                }
            } else {
                result[anchor] = false;
            }
        }
        return result;
    }
}

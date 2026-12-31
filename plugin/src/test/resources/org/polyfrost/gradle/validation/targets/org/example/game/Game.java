package org.example.game;

public class Game {
    private final int limit = Integer.getInteger("limit", 1);
    private int ticks;

    public void tick() {
        ticks++;
        render(ticks);
        render(limit);
    }

    public void render(int x) {
    }

    public void render(String text) {
    }

    public void move(int x, int y) {
    }

    public void move(int x) {
        move(x, 0);
    }
}

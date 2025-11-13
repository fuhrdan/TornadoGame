/*
TornadoGame.java
Single-file Java Swing game "Tornado".

Controls:
  Arrow keys - move tornado (hold keys for continuous movement)
  ESC - quit

Build & run:
  javac TornadoGame.java
  java TornadoGame
*/

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.util.Random;

public class TornadoGame extends JPanel implements ActionListener, KeyListener {
    // Window & map settings
    static final int TILE = 32;
    static final int COLS = 24;
    static final int ROWS = 16;
    static final int WIDTH = COLS * TILE;
    static final int HEIGHT = ROWS * TILE;
    static final int FPS = 60;

    enum TileType { GRASS, ROAD, TREE, HOUSE, COW }
    static class Tile {
        TileType type;
        boolean damaged = false;
        boolean destroyed = false; // for houses
        boolean isRedHouse = false; // special house granting +5s
    }

    Tile[][] map = new Tile[ROWS][COLS];
    Random rnd = new Random();

    // Tornado state
    double tx = WIDTH / 2.0, ty = HEIGHT / 2.0;
    double speed = 180.0; // pixels per second
    boolean up, down, left, right;
    BufferedImage[] tornadoFrames;
    int frameIndex = 0;
    double frameTime = 0;
    double frameInterval = 0.08; // seconds per frame

    // Game state
    double strengthSeconds = 15.0;
    int score = 0;
    Timer gameTimer; // Swing timer for game loop
    long lastTime;

    // Font
    Font hudFont = new Font("SansSerif", Font.BOLD, 16);

    public TornadoGame() {
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setFocusable(true);
        addKeyListener(this);
        initMap();
        tornadoFrames = makeTornadoFrames(5, 24); // 5 frames, size 24x24 px
        lastTime = System.nanoTime();
        gameTimer = new Timer(1000 / FPS, this);
        gameTimer.start();
    }

    // Procedural map generation
    void initMap() {
        // initialize grass
        for (int r = 0; r < ROWS; r++) for (int c = 0; c < COLS; c++) {
            map[r][c] = new Tile();
            map[r][c].type = TileType.GRASS;
        }

        // carve a few roads (some horizontal, some vertical)
        int hRoads = 2 + rnd.nextInt(3);
        int vRoads = 2 + rnd.nextInt(3);
        for (int i = 0; i < hRoads; i++) {
            int row = 1 + rnd.nextInt(ROWS - 2);
            for (int c = 0; c < COLS; c++) map[row][c].type = TileType.ROAD;
            // optionally make a bridge/interrupt
            if (rnd.nextDouble() < 0.6) {
                int gapStart = rnd.nextInt(Math.max(1, COLS/2));
                for (int g = gapStart; g < Math.min(COLS, gapStart + 2 + rnd.nextInt(3)); g++) {
                    map[row][g].type = TileType.GRASS;
                }
            }
        }
        for (int i = 0; i < vRoads; i++) {
            int col = 1 + rnd.nextInt(COLS - 2);
            for (int r = 0; r < ROWS; r++) map[r][col].type = TileType.ROAD;
            if (rnd.nextDouble() < 0.6) {
                int gapStart = rnd.nextInt(Math.max(1, ROWS/2));
                for (int g = gapStart; g < Math.min(ROWS, gapStart + 2 + rnd.nextInt(3)); g++) {
                    map[g][col].type = TileType.GRASS;
                }
            }
        }

        // scatter trees, houses, cows, avoid roads
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (map[r][c].type == TileType.ROAD) continue;
                double p = rnd.nextDouble();
                if (p < 0.18) {
                    map[r][c].type = TileType.TREE;
                } else if (p < 0.28) {
                    map[r][c].type = TileType.HOUSE;
                    // some houses are red (special) - 25% of houses
                    map[r][c].isRedHouse = rnd.nextDouble() < 0.25;
                } else if (p < 0.31) {
                    map[r][c].type = TileType.COW;
                } else {
                    map[r][c].type = TileType.GRASS;
                }
            }
        }

        // ensure some houses exist
        int houseCount = 0;
        for (int r=0;r<ROWS;r++) for (int c=0;c<COLS;c++) if (map[r][c].type==TileType.HOUSE) houseCount++;
        if (houseCount < 5) {
            for (int i=0;i<5;i++){
                int r = rnd.nextInt(ROWS), c = rnd.nextInt(COLS);
                if (map[r][c].type != TileType.ROAD) {
                    map[r][c].type = TileType.HOUSE;
                    map[r][c].isRedHouse = rnd.nextDouble() < 0.4;
                }
            }
        }
    }

    // Create simple pixel-art tornado frames programmatically
    BufferedImage[] makeTornadoFrames(int frames, int size) {
        BufferedImage[] arr = new BufferedImage[frames];
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // background transparent
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0,0,size,size);
            g.setComposite(AlphaComposite.SrcOver);

            // base funnel (gray)
            for (int y = 0; y < size; y++) {
                double t = (double) y / (size-1);
                int w = (int) (size * (0.9 - 0.8 * t)); // narrow at bottom
                int cx = size/2 + (int)(Math.sin(f*0.8 + y*0.18)*2);
                int lx = Math.max(0, cx - w/2);
                int rx = Math.min(size, cx + w/2);
                int alpha = 180 - (int)(t*100);
                g.setColor(new Color(80,80,80,Math.max(60, alpha)));
                g.fillRect(lx, y, Math.max(1, rx-lx), 1);
            }

            // add spiral stripes to convey motion
            for (int s = 0; s < 4; s++) {
                int colSeed = (f*3 + s) % 7;
                int hue = 200 - s*10;
                for (int y = 0; y < size; y++) {
                    double t = (double) y / (size-1);
                    int x = size/2 + (int)((Math.sin(y*0.4 + f*0.6 + s*1.2) * (size*0.25*(1-t))));
                    int thickness = Math.max(1, (int)(2 + (1-t)*3));
                    g.setColor(new Color(120 - s*8, 120 - s*8, 140 + s*6, 120));
                    g.fillRect(Math.max(0,x-thickness/2), y, thickness, 1);
                }
            }

            // little debris dots
            for (int d = 0; d < 8; d++) {
                int x = size/2 + (int)((rnd.nextDouble()-0.5)*(size*0.6));
                int y = (int)(rnd.nextDouble()*size);
                int rdot = 1 + rnd.nextInt(2);
                g.setColor(new Color(160,160,160,180));
                g.fillOval(x, y, rdot, rdot);
            }

            g.dispose();
            arr[f] = img;
        }
        return arr;
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        // Game loop called every frame by Swing Timer
        long now = System.nanoTime();
        double dt = (now - lastTime) / 1_000_000_000.0;
        lastTime = now;
        update(dt);
        repaint();
    }

    void update(double dt) {
        // Movement
        double vx = 0, vy = 0;
        if (left) vx -= 1;
        if (right) vx += 1;
        if (up) vy -= 1;
        if (down) vy += 1;
        // normalize diagonal
        if (vx != 0 || vy != 0) {
            double inv = 1.0 / Math.sqrt(vx*vx + vy*vy);
            vx *= inv * speed;
            vy *= inv * speed;
            tx += vx * dt;
            ty += vy * dt;
        }

        // clamp to screen
        tx = Math.max(0, Math.min(WIDTH-1, tx));
        ty = Math.max(0, Math.min(HEIGHT-1, ty));

        // animation frames
        frameTime += dt;
        if (frameTime >= frameInterval) {
            frameTime = 0;
            frameIndex = (frameIndex + 1) % tornadoFrames.length;
        }

        // Strength countdown
        strengthSeconds -= dt;
        // do tile interactions: get tile under tornado center
        int tr = (int)(ty / TILE);
        int tc = (int)(tx / TILE);
        if (tr >= 0 && tr < ROWS && tc >= 0 && tc < COLS) {
            Tile t = map[tr][tc];
            if (!t.damaged) {
                // mark damaged when tornado passes
                t.damaged = true;
                // if it's a house and not yet destroyed, destroy and score/bonus
                if (t.type == TileType.HOUSE && !t.destroyed) {
                    t.destroyed = true;
                    score += 100;
                    // red houses give +5 seconds
                    if (t.isRedHouse) {
                        strengthSeconds += 5.0;
                        // cap to a reasonable maximum, but allow stacking
                        if (strengthSeconds > 999) strengthSeconds = 999;
                    }
                } else if (t.type == TileType.TREE) {
                    score += 10;
                } else if (t.type == TileType.COW) {
                    score += 40;
                } else if (t.type == TileType.ROAD) {
                    score += 2;
                }
            }
        }

        // Game over check
        if (strengthSeconds <= 0) {
            strengthSeconds = 0;
            // stop game loop
            gameTimer.stop();
            // show a dialog: you lost
            SwingUtilities.invokeLater(() -> {
                int option = JOptionPane.showOptionDialog(this,
                        "Out of strength! Final score: " + score + "\nPlay again?",
                        "Game Over",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.INFORMATION_MESSAGE,
                        null,
                        new Object[] {"Play Again", "Quit"},
                        "Play Again");
                if (option == JOptionPane.YES_OPTION) {
                    restart();
                } else {
                    System.exit(0);
                }
            });
        }
    }

    void restart() {
        initMap();
        tx = WIDTH/2; ty = HEIGHT/2;
        strengthSeconds = 15.0;
        score = 0;
        lastTime = System.nanoTime();
        gameTimer.start();
    }

    // Rendering
    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        // background
        g.setColor(new Color(90, 160, 90));
        g.fillRect(0, 0, WIDTH, HEIGHT);

        // draw tiles
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int x = c * TILE, y = r * TILE;
                Tile t = map[r][c];

                // base tile
                if (t.type == TileType.GRASS) {
                    g.setColor(new Color(100, 170, 80));
                    g.fillRect(x, y, TILE, TILE);
                    // some texture
                    for (int i = 0; i < 3; i++) {
                        int rx = x + (i*7 + (r+c)%4);
                        int ry = y + (i*5 + (r+c)%5);
                        g.setColor(new Color(90,150,70,80));
                        g.fillRect(rx, ry, 2, 1);
                    }
                } else if (t.type == TileType.ROAD) {
                    g.setColor(new Color(140,140,140));
                    g.fillRect(x, y, TILE, TILE);
                    // lane stripe
                    g.setColor(new Color(230,230,230));
                    if (rndHash(r,c) % 2 == 0) {
                        g.fillRect(x + TILE/2 - 1, y + 4, 2, TILE - 8);
                    } else {
                        g.fillRect(x + 4, y + TILE/2 - 1, TILE - 8, 2);
                    }
                } else if (t.type == TileType.TREE) {
                    // grass under
                    g.setColor(new Color(100,170,80));
                    g.fillRect(x, y, TILE, TILE);
                    // trunk
                    g.setColor(new Color(110,60,20));
                    g.fillRect(x + TILE/2 - 3, y + TILE - 12, 6, 12);
                    // canopy
                    g.setColor(new Color(20,120,20));
                    int[] xs = {x+TILE/2, x+4, x+TILE-4};
                    int[] ys = {y+6, y+TILE-6, y+TILE-6};
                    g.fillPolygon(xs, ys, 3);
                } else if (t.type == TileType.HOUSE) {
                    // grass under
                    g.setColor(new Color(100,170,80));
                    g.fillRect(x, y, TILE, TILE);
                    // house base
                    g.setColor(t.isRedHouse ? new Color(200,60,60) : new Color(200,160,100));
                    g.fillRect(x + 4, y + 8, TILE - 8, TILE - 14);
                    // roof
                    g.setColor(new Color(120,40,40));
                    int[] rx = {x+2, x+TILE-2, x+TILE/2};
                    int[] ry = {y+10, y+10, y+2};
                    g.fillPolygon(rx, ry, 3);
                    // door
                    g.setColor(new Color(100,60,40));
                    g.fillRect(x + TILE/2 - 4, y + TILE - 10, 8, 8);
                } else if (t.type == TileType.COW) {
                    // grass under
                    g.setColor(new Color(100,170,80));
                    g.fillRect(x, y, TILE, TILE);
                    // cow body
                    g.setColor(Color.WHITE);
                    g.fillRect(x + 6, y + 10, TILE - 12, TILE/6);
                    // head
                    g.fillRect(x + TILE - 10, y + 8, 6, 6);
                    // spots
                    g.setColor(Color.BLACK);
                    g.fillOval(x + 8, y + 10, 6, 4);
                    g.fillOval(x + 14, y + 11, 5, 3);
                }

                // if damaged, overlay cracked/darker
                if (t.damaged) {
                    g.setColor(new Color(0,0,0,70));
                    g.fillRect(x, y, TILE, TILE);
                    // cracks
                    g.setColor(new Color(0,0,0,120));
                    g.drawLine(x+2, y+TILE-3, x+TILE-3, y+2);
                    g.drawLine(x+2, y+2, x+TILE-3, y+TILE-3);
                }

                // optionally mark destroyed houses differently
                if (t.type == TileType.HOUSE && t.destroyed) {
                    g.setColor(new Color(30,30,30,200));
                    g.fillRect(x+4, y+8, TILE-8, TILE-14);
                    // collapsed roof
                    g.setColor(new Color(70,40,40));
                    g.fillRect(x+3, y+TILE/2, TILE-6, 6);
                }

                // tile border
                g.setColor(new Color(0,0,0,30));
                g.drawRect(x, y, TILE-1, TILE-1);
            }
        }

        // draw tornado at center (pixel-art frames scaled)
        BufferedImage frame = tornadoFrames[frameIndex];
        int fw = frame.getWidth();
        int fh = frame.getHeight();
        int drawW = fw * 2; // scale up
        int drawH = fh * 2;
        int dx = (int)tx - drawW/2;
        int dy = (int)ty - drawH/2;
        g.drawImage(frame, dx, dy, drawW, drawH, null);

        // HUD: strength and score
        g.setFont(hudFont);
        g.setColor(Color.BLACK);
        g.drawString("Strength: " + String.format("%.1f", strengthSeconds) + " s", 10, 20);
        g.drawString("Score: " + score, 10, 40);
        g.drawString("Destroy red houses to gain +5s", 10, 60);
        g.drawString("ESC to quit", WIDTH - 110, 20);

        g.dispose();
    }

    // Simple deterministic hash for stripe choice
    int rndHash(int a, int b) {
        return Math.abs((a * 73856093) ^ (b * 19349663)) % 10;
    }

    // Key handling
    @Override
    public void keyPressed(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.VK_LEFT || k == KeyEvent.VK_A) left = true;
        if (k == KeyEvent.VK_RIGHT || k == KeyEvent.VK_D) right = true;
        if (k == KeyEvent.VK_UP || k == KeyEvent.VK_W) up = true;
        if (k == KeyEvent.VK_DOWN || k == KeyEvent.VK_S) down = true;
        if (k == KeyEvent.VK_ESCAPE) {
            System.exit(0);
        }
    }

    @Override
    public void keyReleased(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.VK_LEFT || k == KeyEvent.VK_A) left = false;
        if (k == KeyEvent.VK_RIGHT || k == KeyEvent.VK_D) right = false;
        if (k == KeyEvent.VK_UP || k == KeyEvent.VK_W) up = false;
        if (k == KeyEvent.VK_DOWN || k == KeyEvent.VK_S) down = false;
    }

    @Override
    public void keyTyped(KeyEvent e) {}

    // Main
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Tornado");
            TornadoGame game = new TornadoGame();
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setResizable(false);
            frame.getContentPane().add(game);
            frame.pack();
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }
}

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.*;
import javax.swing.*;

public class SimpleVirtualWorld extends JPanel implements KeyListener, MouseMotionListener, MouseListener {

    // Camera
    double camX = 0, camY = 5, camZ = 50;
    double yaw = 0, pitch = 0;
    double velY = 0;
    boolean w, a, s, d, sprint, onGround = true;

    // Constants
    final double SPEED = 0.25, SPRINT_MULT = 1.8, GRAVITY = 0.25, JUMP = 7.0, MOUSE_SENSE = 0.004;

    // Environment
    java.util.List<WorldObject> world = new ArrayList<>();
    java.util.List<Particle> particles = new ArrayList<>();
    WorldObject target = null;
    Robot robot;
    boolean mouseCaptured = false;

    // UI
    String message = "Click to start exploring";
    int score = 0;

    public SimpleVirtualWorld() {
        setPreferredSize(new Dimension(1200, 800));
        setBackground(new Color(150, 210, 255));
        addKeyListener(this);
        addMouseMotionListener(this);
        addMouseListener(this);
        setFocusable(true);

        try { robot = new Robot(); } catch (Exception ignored) {}

        createWorld();

        new javax.swing.Timer(16, e -> {
            update();
            repaint();
        }).start();
    }

    void createWorld() {
        Random r = new Random();

        // Ground platforms
        for (int x = -6; x <= 6; x++)
            for (int z = -6; z <= 6; z++)
                world.add(new Platform(x * 15, 0, z * 15, 14, 2, new Color(60, 180, 60)));

        // Buildings
        for (int i = -1; i <= 1; i++) {
            int tint = 50 + new Random().nextInt(100);
            world.add(new Building(i * 25, 0, -25, 15, 20 + tint / 10.0,
                    new Color(200 - tint, 100 + tint, 120 + tint / 2), "Building " + (i + 2)));
        }

        // Trees
        for (int i = 0; i < 10; i++) {
            double x = (r.nextDouble() - 0.5) * 160;
            double z = (r.nextDouble() - 0.5) * 160;
            world.add(new Tree(x, 0, z, 0.7 + r.nextDouble() * 0.6));
        }

        // Collectibles
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            double x = Math.cos(angle) * 35;
            double z = Math.sin(angle) * 35;
            world.add(new Collectible(x, 5, z, new Color(r.nextInt(255), r.nextInt(255), r.nextInt(255))));
        }
    }

    void update() {
        double moveSpeed = sprint ? SPEED * SPRINT_MULT : SPEED;
        double dx = 0, dz = 0;

        if (w) dz -= moveSpeed;
        if (s) dz += moveSpeed;
        if (a) dx -= moveSpeed;
        if (d) dx += moveSpeed;

        double rotX = dx * Math.cos(yaw) - dz * Math.sin(yaw);
        double rotZ = dx * Math.sin(yaw) + dz * Math.cos(yaw);

        camX += rotX;
        camZ += rotZ;

        if (!onGround) velY -= GRAVITY;
        camY += velY;

        if (camY <= 5) { camY = 5; velY = 0; onGround = true; }

        for (WorldObject obj : world) obj.update();
        particles.removeIf(p -> !p.alive);
        for (Particle p : particles) p.update();

        for (WorldObject obj : world) {
            if (obj instanceof Collectible col && !col.collected) {
                double dist = Math.hypot(camX - col.x, camZ - col.z);
                if (dist < 7) {
                    col.collect();
                    score += 10;
                    message = "💎 Collected a gem! Score: " + score;
                    spawnParticles(col.x, col.y, col.z, col.color);
                }
            }
        }

        target = findTarget();
    }

    WorldObject findTarget() {
        WorldObject t = null;
        double closest = 30;
        double lx = Math.sin(yaw), lz = Math.cos(yaw);
        for (WorldObject o : world) {
            double dx = o.x - camX, dz = o.z - camZ;
            double dist = Math.hypot(dx, dz);
            if (dist < 40) {
                double dot = (lx * dx + lz * dz) / (dist);
                if (dot > 0.95 && dist < closest) {
                    closest = dist;
                    t = o;
                }
            }
        }
        return t;
    }

    void spawnParticles(double x, double y, double z, Color color) {
        Random r = new Random();
        for (int i = 0; i < 15; i++)
            particles.add(new Particle(x, y, z, (r.nextDouble() - 0.5) * 0.8, r.nextDouble() * 1.2, (r.nextDouble() - 0.5) * 0.8, color));
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;

        // Sky gradient
        GradientPaint sky = new GradientPaint(0, 0, new Color(150, 210, 255),
                                              0, getHeight(), new Color(60, 150, 240));
        g2.setPaint(sky);
        g2.fillRect(0, 0, getWidth(), getHeight());

        // ✅ Smooth solid green ground
        GradientPaint ground = new GradientPaint(0, getHeight()/2,
                new Color(60, 200, 80),
                0, getHeight(),
                new Color(30, 130, 50));
        g2.setPaint(ground);
        g2.fillRect(0, getHeight()/2, getWidth(), getHeight()/2);

        world.sort(Comparator.<WorldObject>comparingDouble(o -> -distance(o)));
        for (WorldObject o : world)
            o.draw(g2, getWidth(), getHeight(), camX, camY, camZ, yaw, pitch, o == target);

        for (Particle p : particles)
            p.draw(g2, getWidth(), getHeight());

        drawHUD(g2);
    }

    // ✅ Fixed projection (no flying ground)
    Point2D proj(double X, double Y, double Z) {
        double dx = X - camX;
        double dy = Y - camY;
        double dz = Z - camZ;

        double rx = dx * Math.cos(yaw) + dz * Math.sin(yaw);
        double rz = -dx * Math.sin(yaw) + dz * Math.cos(yaw);

        // Limited pitch effect to prevent full scene tilt
        double ry = dy;
        double fz = rz + (dy * Math.sin(pitch) * 0.2);

        if (fz <= 0.1) return null;
        double fov = 600;
        return new Point2D.Double(getWidth() / 2 + rx * fov / fz,
                                  getHeight() / 2 - ry * fov / fz);
    }

    double distance(WorldObject o) {
        return Math.sqrt((o.x - camX) * (o.x - camX) + (o.z - camZ) * (o.z - camZ));
    }

    void drawHUD(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(20, 20, 270, 100, 15, 15);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.PLAIN, 14));
        g.drawString("Score: " + score, 30, 45);
        g.drawString("WASD - Move | SPACE - Jump", 30, 65);
        g.drawString("E - Interact | ESC - Release mouse", 30, 85);

        int cx = getWidth() / 2, cy = getHeight() / 2;
        g.setColor(target != null ? Color.YELLOW : Color.WHITE);
        g.setStroke(new BasicStroke(2));
        g.drawLine(cx - 10, cy, cx + 10, cy);
        g.drawLine(cx, cy - 10, cx, cy + 10);

        g.setFont(new Font("Arial", Font.BOLD, 16));
        g.setColor(Color.GREEN);
        int w = g.getFontMetrics().stringWidth(message);
        g.drawString(message, getWidth() / 2 - w / 2, getHeight() - 40);
    }

    // ==== CLASSES ====
    abstract class WorldObject {
        double x, y, z;
        Color color;
        WorldObject(double x, double y, double z, Color c) { this.x = x; this.y = y; this.z = z; this.color = c; }
        abstract void draw(Graphics2D g, int w, int h, double camX, double camY, double camZ, double yaw, double pitch, boolean hl);
        void update() {}
        void interact() {}
    }

    class Building extends WorldObject {
        double h;
        String name;
        Building(double x, double y, double z, double w, double h, Color c, String n) {
            super(x, y, z, c); this.h = h; this.name = n;
        }
        void draw(Graphics2D g, int W, int H, double cx, double cy, double cz, double yaw, double pitch, boolean hl) {
            Point2D base = proj(x, y, z);
            if (base != null) {
                int size = (int)(100 / (Math.abs(base.getY() - H / 2) / 50 + 5));
                g.setColor(hl ? color.brighter() : color);
                g.fillRect((int) base.getX() - size / 2, (int) base.getY() - size - (int) h / 2, size, size + (int) h);
                g.setColor(Color.BLACK);
                g.drawRect((int) base.getX() - size / 2, (int) base.getY() - size - (int) h / 2, size, size + (int) h);
            }
        }
        @Override void interact() { color = new Color((int)(Math.random() * 255), (int)(Math.random() * 255), (int)(Math.random() * 255)); message = "🏠 Building color changed!"; }
    }

    class Tree extends WorldObject {
        double scale;
        double sway = 0;
        Tree(double x, double y, double z, double scale) { super(x, y, z, new Color(100, 70, 30)); this.scale = scale; }
        void update() { sway = Math.sin(System.currentTimeMillis() / 400.0 + x) * 3; }
        void draw(Graphics2D g, int W, int H, double cx, double cy, double cz, double yaw, double pitch, boolean hl) {
            Point2D base = proj(x, y, z);
            if (base != null) {
                double dist = distance(this);
                int size = (int)(70 * scale / (dist / 10 + 1));
                g.setColor(new Color(120, 70, 30));
                g.fillRect((int) base.getX() - 4, (int) base.getY() - size / 2, 8, size / 2);
                g.setColor(new Color(30, 140, 50, 220));
                g.fillOval((int) (base.getX() - size / 2 + sway), (int) base.getY() - size, size, size);
            }
        }
        @Override void interact() { message = "🌳 You rustled the tree!"; }
    }

    class Platform extends WorldObject {
        double w, h;
        Platform(double x, double y, double z, double w, double h, Color c) { super(x, y, z, c); this.w = w; this.h = h; }
        void draw(Graphics2D g, int W, int H, double cx, double cy, double cz, double yaw, double pitch, boolean hl) {
            Point2D p = proj(x, y, z);
            if (p != null) {
                int size = (int)(300 / (distance(this) + 1));
                g.setColor(hl ? color.brighter() : color);
                g.fillRect((int)p.getX() - size/2, (int)p.getY() - 10, size, 10);
            }
        }
    }

    class Collectible extends WorldObject {
        boolean collected = false;
        Collectible(double x, double y, double z, Color c) { super(x, y, z, c); }
        void update() { y = 5 + Math.sin(System.currentTimeMillis() / 400.0 + x) * 2; }
        void draw(Graphics2D g, int W, int H, double cx, double cy, double cz, double yaw, double pitch, boolean hl) {
            if (collected) return;
            Point2D p = proj(x, y, z);
            if (p != null) {
                double dist = distance(this);
                int size = (int)(60 / (dist / 10 + 1));
                g.setColor(hl ? color.brighter() : color);
                g.fillOval((int)p.getX() - size/2, (int)p.getY() - size/2, size, size);
                g.setColor(Color.WHITE);
                g.drawOval((int)p.getX() - size/2, (int)p.getY() - size/2, size, size);
            }
        }
        void collect() { collected = true; }
    }

    class Particle {
        double x, y, z, vx, vy, vz;
        Color color; int life = 50; boolean alive = true;
        Particle(double x, double y, double z, double vx, double vy, double vz, Color c) {
            this.x=x; this.y=y; this.z=z; this.vx=vx; this.vy=vy; this.vz=vz; this.color=c;
        }
        void update() { x+=vx; y+=vy; z+=vz; vy-=0.05; if (--life<=0) alive=false; }
        void draw(Graphics2D g, int W, int H) {
            Point2D p = proj(x, y, z);
            if (p!=null) {
                int alpha=(int)(255*(life/50.0));
                g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha));
                g.fillOval((int)p.getX()-2, (int)p.getY()-2, 4, 4);
            }
        }
    }

    // ==== INPUT ====
    @Override public void keyPressed(KeyEvent e) {
        switch (e.getKeyCode()) {
            case KeyEvent.VK_W -> w = true;
            case KeyEvent.VK_S -> s = true;
            case KeyEvent.VK_A -> a = true;
            case KeyEvent.VK_D -> d = true;
            case KeyEvent.VK_SHIFT -> sprint = true;
            case KeyEvent.VK_SPACE -> { if (onGround) { velY = JUMP; onGround = false; } }
            case KeyEvent.VK_E -> { if (target != null) target.interact(); }
        }
    }
    @Override public void keyReleased(KeyEvent e) {
        switch (e.getKeyCode()) {
            case KeyEvent.VK_W -> w = false;
            case KeyEvent.VK_S -> s = false;
            case KeyEvent.VK_A -> a = false;
            case KeyEvent.VK_D -> d = false;
            case KeyEvent.VK_SHIFT -> sprint = false;
        }
    }
    @Override public void keyTyped(KeyEvent e) {}

    @Override public void mouseMoved(MouseEvent e) {
        if (mouseCaptured) {
            int cx = getWidth() / 2, cy = getHeight() / 2;
            int dx = e.getX() - cx, dy = e.getY() - cy;
            yaw += dx * MOUSE_SENSE;
            pitch -= dy * MOUSE_SENSE;
            pitch = Math.max(-0.6, Math.min(0.6, pitch)); // ✅ realistic limit
            if (robot != null && (Math.abs(dx) > 5 || Math.abs(dy) > 5)) {
                Point loc = getLocationOnScreen();
                robot.mouseMove(loc.x + cx, loc.y + cy);
            }
        }
    }
    @Override public void mouseDragged(MouseEvent e) { mouseMoved(e); }
    @Override public void mouseClicked(MouseEvent e) {
        if (!mouseCaptured) {
            mouseCaptured = true;
            setCursor(getToolkit().createCustomCursor(new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB), new Point(), "blank"));
            message = "Mouse captured - press ESC to release";
        }
    }
    @Override public void mousePressed(MouseEvent e) {}
    @Override public void mouseReleased(MouseEvent e) {}
    @Override public void mouseEntered(MouseEvent e) {}
    @Override public void mouseExited(MouseEvent e) {}

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame f = new JFrame("🌍 Interactive Virtual Reality World");
            SimpleVirtualWorld w = new SimpleVirtualWorld();
            f.add(w);
            f.pack();
            f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            f.setLocationRelativeTo(null);
            f.setVisible(true);

            w.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "release");
            w.getActionMap().put("release", new AbstractAction() {
                public void actionPerformed(ActionEvent e) {
                    w.mouseCaptured = false;
                    w.setCursor(Cursor.getDefaultCursor());
                    w.message = "Mouse released - click to capture again";
                }
            });
        });
    }
}

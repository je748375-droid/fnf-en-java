package fnf;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Cargador y reproductor de animaciones Sparrow Atlas (PNG + XML). */
public class SparrowSprite {
    private static final long FRAME_TIME_MS = 1000L / 24L;
    private static final Pattern FRAME_SUFFIX = Pattern.compile("\\d{4}$");

    private static final class Frame {
        final BufferedImage image;
        final int offsetX, offsetY, canvasWidth, canvasHeight;
        Frame(BufferedImage image, int offsetX, int offsetY, int canvasWidth, int canvasHeight) {
            this.image = image;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.canvasWidth = canvasWidth;
            this.canvasHeight = canvasHeight;
        }
    }

    private static final class Animation {
        final ArrayList<Frame> frames = new ArrayList<Frame>();
    }

    private final Map<String, Animation> animations = new LinkedHashMap<String, Animation>();
    private String currentPrefix = "";
    private int frameIndex = 0;
    private long lastFrameTime = 0L;
    private boolean finished = false;
    private String idlePrefix = "idle";
    private int drawWidth = -1;
    private int drawHeight = -1;

    public SparrowSprite(File pngFile, File xmlFile) throws Exception {
        load(pngFile, xmlFile);
        if (!animations.containsKey(idlePrefix) && !animations.isEmpty()) {
            boolean foundIdle = false;
            for (String name : animations.keySet()) {
                if (name.toLowerCase().contains("idle")) { idlePrefix = name; foundIdle = true; break; }
            }
            if (!foundIdle) idlePrefix = animations.keySet().iterator().next();
        }
        play(idlePrefix, true);
    }

    public SparrowSprite(String pngPath, String xmlPath) throws Exception {
        this(new File(pngPath), new File(xmlPath));
    }

    private void load(File pngFile, File xmlFile) throws Exception {
        BufferedImage atlas = ImageIO.read(pngFile);
        if (atlas == null) throw new IllegalArgumentException("No se pudo leer el PNG: " + pngFile);

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        Document document = factory.newDocumentBuilder().parse(xmlFile);
        NodeList nodes = document.getElementsByTagName("SubTexture");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            String name = element.getAttribute("name");
            if (name.length() == 0) continue;
            int x = integer(element, "x", 0);
            int y = integer(element, "y", 0);
            int width = integer(element, "width", 0);
            int height = integer(element, "height", 0);
            if (width <= 0 || height <= 0 || x < 0 || y < 0 || x + width > atlas.getWidth() || y + height > atlas.getHeight()) continue;

            int frameX = integer(element, "frameX", 0);
            int frameY = integer(element, "frameY", 0);
            int frameWidth = integer(element, "frameWidth", width);
            int frameHeight = integer(element, "frameHeight", height);
            // Sparrow expresa frameX/frameY como desplazamientos negativos.
            Frame frame = new Frame(atlas.getSubimage(x, y, width, height), -frameX, -frameY,
                    Math.max(width, frameWidth), Math.max(height, frameHeight));
            Matcher matcher = FRAME_SUFFIX.matcher(name);
            String prefix = matcher.find() ? name.substring(0, matcher.start()) : name;
            Animation animation = animations.get(prefix);
            if (animation == null) {
                animation = new Animation();
                animations.put(prefix, animation);
            }
            animation.frames.add(frame);
        }
        if (animations.isEmpty()) throw new IllegalArgumentException("El XML no contiene SubTexture válidos: " + xmlFile);
    }

    private static int integer(Element element, String attribute, int fallback) {
        String value = element.getAttribute(attribute);
        if (value == null || value.length() == 0) return fallback;
        try { return Integer.parseInt(value); } catch (NumberFormatException ex) { return fallback; }
    }

    /** Define el nombre de la animación de reposo, normalmente "idle". */
    public void setIdlePrefix(String prefix) {
        if (prefix == null) return;
        if (animations.containsKey(prefix)) { idlePrefix = prefix; return; }
        for (String name : animations.keySet()) {
            if (name.toLowerCase().contains(prefix.toLowerCase())) { idlePrefix = name; return; }
        }
    }

    /** Busca un prefijo por coincidencia parcial, útil con nombres de Psych Engine. */
    public boolean playMatching(String[] candidates, boolean forceRestart) {
        for (String candidate : candidates) {
            for (String name : animations.keySet()) {
                if (name.equalsIgnoreCase(candidate) || name.toLowerCase().contains(candidate.toLowerCase())) {
                    play(name, forceRestart);
                    return true;
                }
            }
        }
        return false;
    }

    /** Fuerza una pose o animación. Las animaciones distintas de idle vuelven a idle al terminar. */
    public void playIdle() {
        play(idlePrefix, true);
    }

    public void play(String prefix, boolean forceRestart) {
        if (prefix == null || !animations.containsKey(prefix)) return;
        if (!forceRestart && prefix.equals(currentPrefix)) return;
        currentPrefix = prefix;
        frameIndex = 0;
        lastFrameTime = System.currentTimeMillis();
        finished = false;
    }

    public void update() {
        Animation animation = animations.get(currentPrefix);
        if (animation == null || animation.frames.size() <= 1 || finished) return;
        long now = System.currentTimeMillis();
        if (now - lastFrameTime < FRAME_TIME_MS) return;
        long elapsedFrames = Math.max(1L, (now - lastFrameTime) / FRAME_TIME_MS);
        lastFrameTime += elapsedFrames * FRAME_TIME_MS;
        frameIndex += (int) Math.min(Integer.MAX_VALUE, elapsedFrames);
        if (frameIndex >= animation.frames.size()) {
            if (!currentPrefix.equals(idlePrefix)) {
                play(idlePrefix, true);
            } else {
                frameIndex %= animation.frames.size();
            }
        }
    }

    public void draw(Graphics2D graphics, int x, int y) {
        draw(graphics, x, y, drawWidth, drawHeight);
    }

    /** drawWidth/drawHeight menores o iguales a cero usan el tamaño nativo del fotograma. */
    public void draw(Graphics2D graphics, int x, int y, int width, int height) {
        Animation animation = animations.get(currentPrefix);
        if (animation == null || animation.frames.isEmpty()) return;
        Frame frame = animation.frames.get(Math.min(frameIndex, animation.frames.size() - 1));
        int targetW = width > 0 ? width : frame.canvasWidth;
        int targetH = height > 0 ? height : frame.canvasHeight;
        double scaleX = targetW / (double) frame.canvasWidth;
        double scaleY = targetH / (double) frame.canvasHeight;
        int imageX = x + (int) Math.round(frame.offsetX * scaleX);
        int imageY = y + (int) Math.round(frame.offsetY * scaleY);
        int imageW = (int) Math.round(frame.image.getWidth() * scaleX);
        int imageH = (int) Math.round(frame.image.getHeight() * scaleY);
        Object oldHint = graphics.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        graphics.drawImage(frame.image, imageX, imageY, imageW, imageH, null);
        if (oldHint != null) graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldHint);
    }

    public void setDrawSize(int width, int height) { drawWidth = width; drawHeight = height; }
    public String getCurrentPrefix() { return currentPrefix; }
    public boolean hasAnimation(String prefix) { return animations.containsKey(prefix); }
    public boolean isFinished() { return finished; }
}

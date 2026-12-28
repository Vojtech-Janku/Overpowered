package io.github.vojtechjanku.overpowered.avatar;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * The avatar as one SVG picture: a pose's layers painted in order, with the items a player wears.
 *
 * <p>Each pose is a file in {@code src/main/resources/avatar/}, written by
 * {@code tools/silhouettes/layers.py}: its layers, the lowest first. A layer shows when an item in
 * its {@code when} is worn (always, when {@code when} is empty) together with every item in its
 * {@code also}, and not when an item in its {@code unless} is worn: a bought sword hides the figure's
 * own weapon. {@code svg} is what it looks like, with the item's picture inside it, and {@code shape}
 * its plain outline, which the aura is cut to; a layer without one is its own outline. Layers marked
 * {@code fx} are effects, left out of that outline.
 *
 * <p>A petrified player is a statue instead, see {@link #statue}.
 */
@Component
public class AvatarArt {

    /** One layer of a pose, as the drawing tool writes it. */
    record Layer(String name, String svg, String shape, List<String> when, List<String> also, List<String> unless,
                 boolean fx) {

        String outline() {
            return shape == null ? svg : shape;
        }
    }

    record Pose(List<Layer> layers) { }

    /** The layers of the figure itself; every other one is something it wears. */
    private static final Set<String> FIGURE = Set.of("body", "body-hair", "own-weapon", "mended");

    private static final String FRAME = "0 0 200 300";
    /** With room round the figure, for what floats about it. The .avatar.wide rules in app.css have the same numbers. */
    private static final String WIDE_FRAME = "-12 -48 224 348";

    /** Everything the wide frame shows, as attributes. */
    private static final String ALL = "x=\"-12\" y=\"-48\" width=\"224\" height=\"348\"";

    /**
     * What a statue is made with: the rock, moved for every pose so that no two crack alike; "white"
     * for cutting a shape out of it; "round" darkens a shape away from the light, and "drawn" keeps
     * the bright lines of an item's picture. The size of the rock is in tools/silhouettes/stone.py.
     */
    private static final String STONE = """
            <defs>
            <pattern id="stone-rock" patternUnits="userSpaceOnUse" x="%d" y="%d" width="240" height="360">\
            <image width="240" height="360" href="%s"/></pattern>
            <filter id="stone-white" x="-10%%" y="-10%%" width="120%%" height="120%%" color-interpolation-filters="sRGB">
            <feColorMatrix values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  0 0 0 1 0"/></filter>
            <filter id="stone-round" x="-10%%" y="-10%%" width="120%%" height="120%%" color-interpolation-filters="sRGB">
            <feGaussianBlur in="SourceAlpha" stdDeviation="3.2"/>
            <feDiffuseLighting surfaceScale="11" diffuseConstant="1" lighting-color="#fff">\
            <feDistantLight azimuth="227" elevation="42"/></feDiffuseLighting>
            <feColorMatrix values="0 0 0 0 .02  0 0 0 0 .02  0 0 0 0 .04  -1.25 0 0 0 .95"/>
            <feComposite in2="SourceAlpha" operator="in"/></filter>
            <filter id="stone-drawn" x="-10%%" y="-10%%" width="120%%" height="120%%" color-interpolation-filters="sRGB">
            <feColorMatrix values="0 0 0 0 .86  0 0 0 0 .87  0 0 0 0 .88  .5 .75 .25 0 -.13"/>
            <feComposite in2="SourceAlpha" operator="in"/></filter>
            </defs>
            """;

    private final Map<String, Pose> poses;
    /** The light and shade of each pose's body, as an image's address. */
    private final Map<String, String> forms;
    private final String rock;

    public AvatarArt(JsonMapper json) throws IOException {
        Map<String, Pose> loaded = new HashMap<>();
        for (Resource file : new PathMatchingResourcePatternResolver().getResources("classpath:avatar/*.json")) {
            String pose = file.getFilename().replace(".json", "");
            try (InputStream in = file.getInputStream()) {
                loaded.put(pose, json.readValue(in, Pose.class));
            }
        }
        this.poses = Map.copyOf(loaded);
        Map<String, String> shades = new HashMap<>();
        for (String pose : loaded.keySet()) {
            shades.put(pose, picture(pose + ".form.webp"));
        }
        this.forms = Map.copyOf(shades);
        this.rock = picture("stone.webp");
    }

    /** A picture from {@code avatar/} as an address that holds it: an SVG in an img can load no other file. */
    private static String picture(String file) throws IOException {
        byte[] bytes = new ClassPathResource("avatar/" + file).getContentAsByteArray();
        return "data:image/webp;base64," + Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * The SVG of {@code pose}, such as {@code bard-2}, wearing the items named in {@code wear};
     * empty for an unknown pose. An item it does not know is ignored. Without {@code effects}, the
     * outline the aura is cut to: plain shapes, no glowing eyes, no sparks, no element. With
     * {@code wide}, in the frame with room round the figure.
     */
    public Optional<String> compose(String pose, Set<String> wear, boolean effects, boolean wide) {
        Pose found = poses.get(pose);
        if (found == null) {
            return Optional.empty();
        }
        StringBuilder svg = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"")
                .append(wide ? WIDE_FRAME : FRAME).append("\">");
        for (Layer layer : found.layers()) {
            if (!shows(layer, wear, effects)) {
                continue;
            }
            svg.append("<g class=\"").append(layer.name()).append("\">")
                    .append(effects ? layer.svg() : layer.outline())
                    .append("</g>");
        }
        return Optional.of(svg.append("</svg>\n").toString());
    }

    /**
     * {@code pose} turned to stone with everything it wears, without the effects: a statue neither
     * glows nor burns. The figure and its gear are cut out of one cracked rock, and shaded
     * (tools/silhouettes/form.py) so they are not flat.
     */
    public Optional<String> statue(String pose, Set<String> wear, boolean wide) {
        Pose found = poses.get(pose);
        if (found == null) {
            return Optional.empty();
        }
        List<Layer> back = new ArrayList<>();
        List<Layer> figure = new ArrayList<>();
        List<Layer> front = new ArrayList<>();
        for (Layer layer : found.layers()) {
            if (shows(layer, wear, false)) {
                (FIGURE.contains(layer.name()) ? figure : figure.isEmpty() ? back : front).add(layer);
            }
        }
        int place = pose.hashCode();
        String form = "<image width=\"200\" height=\"300\" opacity=\"%s\" href=\"" + forms.get(pose) + "\"/>";
        return Optional.of("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"" + (wide ? WIDE_FRAME : FRAME) + "\">"
                + STONE.formatted(Math.floorMod(place, 240), Math.floorMod(place >> 8, 360), rock)
                + cut("stone-back", back, "") + drawn("stone-back", back)
                + cut("stone-figure", figure, form.formatted("1"))
                // The body still shows a little through what it wears.
                + cut("stone-front", front, form.formatted(".6")) + drawn("stone-front", front)
                + "</svg>\n");
    }

    /** {@code layers} as one shape cut out of the rock, with {@code shade} over it. */
    private static String cut(String id, List<Layer> layers, String shade) {
        if (layers.isEmpty()) {
            return "";
        }
        StringBuilder svg = new StringBuilder("<defs><g id=\"").append(id).append("\">");
        for (Layer layer : layers) {
            svg.append("<g class=\"").append(layer.name()).append("\">").append(layer.svg()).append("</g>");
        }
        return svg.append("</g><mask id=\"").append(id).append("-cut\" maskUnits=\"userSpaceOnUse\" ").append(ALL)
                .append("><use href=\"#").append(id).append("\" filter=\"url(#stone-white)\"/></mask></defs>")
                .append("<g mask=\"url(#").append(id).append("-cut)\"><rect ").append(ALL)
                .append(" fill=\"url(#stone-rock)\"/>").append(shade).append("</g>").toString();
    }

    /** The shading and the bright lines of worn {@code layers}, over their stone. */
    private static String drawn(String id, List<Layer> layers) {
        return layers.isEmpty() ? "" : "<use href=\"#" + id + "\" filter=\"url(#stone-round)\"/>"
                + "<use href=\"#" + id + "\" filter=\"url(#stone-drawn)\"/>";
    }

    private static boolean shows(Layer layer, Set<String> wear, boolean effects) {
        if (layer.fx() && !effects) {
            return false;
        }
        if (!layer.when().isEmpty() && layer.when().stream().noneMatch(wear::contains)) {
            return false;
        }
        return wear.containsAll(layer.also()) && layer.unless().stream().noneMatch(wear::contains);
    }
}

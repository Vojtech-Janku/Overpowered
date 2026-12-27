package io.github.vojtechjanku.overpowered.avatar;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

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

    private static final String FRAME = "0 0 200 300";
    /** With room round the figure, for what floats about it. The .avatar.wide rules in app.css have the same numbers. */
    private static final String WIDE_FRAME = "-12 -48 224 348";

    private final Map<String, Pose> poses;

    public AvatarArt(JsonMapper json) throws IOException {
        Map<String, Pose> loaded = new HashMap<>();
        for (Resource file : new PathMatchingResourcePatternResolver().getResources("classpath:avatar/*.json")) {
            String pose = file.getFilename().replace(".json", "");
            try (InputStream in = file.getInputStream()) {
                loaded.put(pose, json.readValue(in, Pose.class));
            }
        }
        this.poses = Map.copyOf(loaded);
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

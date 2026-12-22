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
 * its {@code when} is worn (always, when {@code when} is empty), and not when an item in its
 * {@code unless} is worn: a bought sword hides the figure's own weapon. Layers marked {@code fx} are
 * effects, left out of the outline the aura is cut to. A layer with {@code wrap} is drawn through
 * the filter of that item: the weapon's element.
 */
@Component
public class AvatarArt {

    /** One layer of a pose, as the drawing tool writes it. */
    record Layer(String name, String svg, List<String> when, List<String> unless, boolean fx, String wrap) { }

    record Pose(List<Layer> layers) { }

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
     * outline the aura is cut to: no glowing eyes, no sparks, no element.
     */
    public Optional<String> compose(String pose, Set<String> wear, boolean effects) {
        Pose found = poses.get(pose);
        if (found == null) {
            return Optional.empty();
        }
        StringBuilder svg = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 300\">");
        for (Layer layer : found.layers()) {
            if (!shows(layer, wear, effects)) {
                continue;
            }
            svg.append("<g class=\"").append(layer.name()).append("\">");
            if (effects && layer.wrap() != null && wear.contains(layer.wrap())) {
                svg.append("<g filter=\"url(#element)\">").append(layer.svg()).append("</g>");
            } else {
                svg.append(layer.svg());
            }
            svg.append("</g>");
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
        return layer.unless().stream().noneMatch(wear::contains);
    }
}

package io.github.vojtechjanku.overpowered.avatar;

import java.util.Arrays;
import java.util.Set;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

/**
 * The avatar picture: {@code /avatar/bard-2.svg?wear=horned-helmet,crimson-cloak}. It depends only
 * on the pose and the items, never on who asks, so the browser keeps it and asks again only to
 * check that it has not changed. With {@code stone=true} it is the statue of a petrified player.
 */
@RestController
public class AvatarController {

    private static final MediaType SVG = MediaType.valueOf("image/svg+xml");

    private final AvatarArt art;

    public AvatarController(AvatarArt art) {
        this.art = art;
    }

    @GetMapping("/avatar/{pose}.svg")
    public ResponseEntity<String> avatar(@PathVariable String pose, @RequestParam(defaultValue = "") String wear,
                                         @RequestParam(defaultValue = "true") boolean effects,
                                         @RequestParam(defaultValue = "false") boolean wide,
                                         @RequestParam(defaultValue = "false") boolean stone, WebRequest request) {
        // copyOf, not of: an item named twice is worn once instead of failing.
        Set<String> items = Set.copyOf(Arrays.asList(StringUtils.commaDelimitedListToStringArray(wear)));
        return (stone ? art.statue(pose, items, wide) : art.compose(pose, items, effects, wide))
                .map(svg -> {
                    String etag = "\"" + Integer.toHexString(svg.hashCode()) + "\"";
                    if (request.checkNotModified(etag)) {
                        return ResponseEntity.status(304).eTag(etag).<String>build();
                    }
                    return ResponseEntity.ok().contentType(SVG).eTag(etag).cacheControl(CacheControl.noCache()).body(svg);
                })
                .orElse(ResponseEntity.notFound().build());
    }
}

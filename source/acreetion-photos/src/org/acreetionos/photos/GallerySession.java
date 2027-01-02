package org.acreetionos.photos;

import java.util.ArrayList;
import java.util.List;

/** Hand-off between the gallery grid, albums and the viewer in the same process. */
public final class GallerySession {
    public static List<PhotoItem> items = new ArrayList<PhotoItem>();
    public static int index = 0;

    private GallerySession() {}

    public static void open(List<PhotoItem> list, int position) {
        items = new ArrayList<PhotoItem>(list);
        index = Math.max(0, Math.min(position, items.size() - 1));
    }
}

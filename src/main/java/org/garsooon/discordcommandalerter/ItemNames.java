package org.garsooon.discordcommandalerter;

import org.bukkit.Material;

final class ItemNames {
    private ItemNames() {
    }

    static String of(Material material, int data) {
        String name = pretty(material.name());
        if (data != 0 && material.getMaxDurability() <= 0) {
            name += ":" + data;
        }
        return name;
    }

    static String unknown(int typeId) {
        return "Item " + typeId;
    }

    private static String pretty(String materialName) {
        StringBuilder out = new StringBuilder(materialName.length());
        boolean startOfWord = true;
        for (char c : materialName.toCharArray()) {
            if (c == '_') {
                out.append(' ');
                startOfWord = true;
            } else {
                out.append(startOfWord ? Character.toUpperCase(c) : Character.toLowerCase(c));
                startOfWord = false;
            }
        }
        return out.toString();
    }
}

package com.craftserver.moneyrankshop;

import org.bukkit.Material;
import java.util.List;
import java.util.Map;

public record RankDefinition(String id, String displayName, Material material, List<String> description,
                             String luckPermsGroup, boolean enabled, Map<Integer, Double> prices) { }

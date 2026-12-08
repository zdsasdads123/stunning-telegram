package ru.lunarix.jackpack.recipe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import ru.lunarix.jackpack.LunarixJackpack;
import ru.lunarix.jackpack.config.Settings;
import ru.lunarix.jackpack.item.ItemFactory;
import ru.lunarix.jackpack.item.ItemRef;

/**
 * Loads recipes.yml and registers each recipe with the server by base material only, so vanilla crafting
 * consumes the ingredients normally; {@link CraftListener} then validates the real items slot by slot.
 */
public final class RecipeManager {

    private final LunarixJackpack plugin;
    private final List<JetpackRecipe> recipes = new ArrayList<>();
    private final Set<NamespacedKey> registered = new HashSet<>();

    public RecipeManager(LunarixJackpack plugin) {
        this.plugin = plugin;
    }

    public void load(ConfigurationSection file) {
        unregister(false);
        recipes.clear();
        ConfigurationSection section = file.getConfigurationSection("recipes");
        if (section == null) {
            plugin.getLogger().warning("recipes.yml: секция recipes не найдена — рецептов не будет.");
            Bukkit.updateRecipes();
            return;
        }
        for (String id : section.getKeys(false)) {
            ConfigurationSection recipe = section.getConfigurationSection(id);
            if (recipe == null || !recipe.getBoolean("enabled", true)) {
                continue;
            }
            try {
                recipes.add(parse(id, recipe));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("recipes.yml: рецепт '" + id + "' пропущен — " + e.getMessage() + ".");
            }
        }
        register();
    }

    private JetpackRecipe parse(String rawId, ConfigurationSection section) {
        String id = rawId.toLowerCase(Locale.ROOT);
        if (!Settings.ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("id может содержать только a-z, 0-9, _ и -");
        }
        ItemRef result = ItemRef.parse(section.getString("result"));
        ItemStack resultItem = items().create(result, 1);
        if (resultItem == null) {
            throw new IllegalArgumentException("результат " + result + " не описан в config.yml");
        }
        int amount = Math.clamp(section.getInt("amount", 1), 1, resultItem.getMaxStackSize());

        List<String> rows = section.getStringList("shape");
        if (rows.isEmpty() || rows.size() > 3) {
            throw new IllegalArgumentException("shape должен содержать от 1 до 3 строк");
        }
        int fullWidth = rows.stream().mapToInt(String::length).max().orElse(0);
        if (fullWidth == 0 || fullWidth > 3) {
            throw new IllegalArgumentException("строки shape должны быть длиной от 1 до 3 символов");
        }

        ConfigurationSection ingredientSection = section.getConfigurationSection("ingredients");
        if (ingredientSection == null) {
            throw new IllegalArgumentException("нет секции ingredients");
        }
        Map<Character, ItemRef> legend = new LinkedHashMap<>();
        for (String symbol : ingredientSection.getKeys(false)) {
            if (symbol.length() != 1 || symbol.charAt(0) == ' ') {
                throw new IllegalArgumentException("ключ ингредиента '" + symbol + "' должен быть одним символом");
            }
            ItemRef ref = ItemRef.parse(ingredientSection.getString(symbol));
            if (items().baseMaterial(ref) == null) {
                throw new IllegalArgumentException("ингредиент " + ref + " не описан в config.yml");
            }
            legend.put(symbol.charAt(0), ref);
        }

        // Trim empty outer rows and columns, as vanilla does with shaped patterns.
        int minX = fullWidth, maxX = -1, minY = rows.size(), maxY = -1;
        for (int y = 0; y < rows.size(); y++) {
            String row = rows.get(y);
            for (int x = 0; x < row.length(); x++) {
                if (row.charAt(x) != ' ') {
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        if (maxX < 0) {
            throw new IllegalArgumentException("shape пустой");
        }
        int width = maxX - minX + 1;
        int height = maxY - minY + 1;
        ItemRef[] cells = new ItemRef[width * height];
        String[] shape = new String[height];
        Map<Character, ItemRef> used = new LinkedHashMap<>();
        for (int y = 0; y < height; y++) {
            String row = rows.get(y + minY);
            StringBuilder trimmed = new StringBuilder(width);
            for (int x = 0; x < width; x++) {
                int column = x + minX;
                char symbol = column < row.length() ? row.charAt(column) : ' ';
                trimmed.append(symbol);
                if (symbol == ' ') {
                    continue;
                }
                ItemRef ref = legend.get(symbol);
                if (ref == null) {
                    throw new IllegalArgumentException("символ '" + symbol + "' из shape не описан в ingredients");
                }
                cells[y * width + x] = ref;
                used.put(symbol, ref);
            }
            shape[y] = trimmed.toString();
        }
        return new JetpackRecipe(id, new NamespacedKey(plugin, id), result, amount, width, height, cells, shape, used);
    }

    private void register() {
        for (JetpackRecipe recipe : recipes) {
            ShapedRecipe shaped = new ShapedRecipe(recipe.key(), items().create(recipe.result(), recipe.amount()));
            shaped.shape(recipe.shape());
            recipe.ingredients().forEach((symbol, ref) ->
                shaped.setIngredient(symbol, new RecipeChoice.MaterialChoice(items().baseMaterial(ref))));
            shaped.setCategory(recipe.result().kind() == ItemRef.Kind.JETPACK
                ? CraftingBookCategory.EQUIPMENT
                : CraftingBookCategory.MISC);
            if (Bukkit.addRecipe(shaped, false)) {
                registered.add(recipe.key());
            } else {
                plugin.getLogger().warning("Не удалось зарегистрировать рецепт '" + recipe.id() + "'.");
            }
        }
        Bukkit.updateRecipes();
    }

    public void unregister(boolean resend) {
        if (registered.isEmpty()) {
            return;
        }
        registered.forEach(key -> Bukkit.removeRecipe(key, false));
        registered.clear();
        if (resend) {
            Bukkit.updateRecipes();
        }
    }

    public boolean isOurs(Recipe recipe) {
        return recipe instanceof Keyed keyed && registered.contains(keyed.getKey());
    }

    /** @return the item to craft from this grid, or null if no recipe matches the exact items */
    public ItemStack resultFor(ItemStack[] matrix) {
        for (JetpackRecipe recipe : recipes) {
            if (registered.contains(recipe.key()) && recipe.matches(matrix, items())) {
                return craft(recipe, matrix);
            }
        }
        return null;
    }

    /** An upgraded jetpack keeps the enchantments and armor trim of the jetpack used in the recipe. */
    private ItemStack craft(JetpackRecipe recipe, ItemStack[] matrix) {
        ItemStack result = items().create(recipe.result(), recipe.amount());
        if (result == null || recipe.result().kind() != ItemRef.Kind.JETPACK) {
            return result;
        }
        for (ItemStack ingredient : matrix) {
            if (items().jetpackTier(ingredient) == null) {
                continue;
            }
            ingredient.getEnchantments().forEach(result::addUnsafeEnchantment);
            if (ingredient.getItemMeta() instanceof ArmorMeta from && from.hasTrim()) {
                result.editMeta(ArmorMeta.class, to -> to.setTrim(from.getTrim()));
            }
            break;
        }
        return result;
    }

    public JetpackRecipe findByResult(ItemRef ref) {
        for (JetpackRecipe recipe : recipes) {
            if (recipe.result().kind() == ref.kind() && recipe.result().id().equals(ref.id())) {
                return recipe;
            }
        }
        return null;
    }

    public List<JetpackRecipe> all() {
        return Collections.unmodifiableList(recipes);
    }

    private ItemFactory items() {
        return plugin.items();
    }
}

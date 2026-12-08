package ru.lunarix.jackpack.recipe;

import java.util.Map;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import ru.lunarix.jackpack.item.ItemFactory;
import ru.lunarix.jackpack.item.ItemRef;

/** A shaped recipe from recipes.yml, trimmed to its used rows and columns like vanilla does. */
public final class JetpackRecipe {

    private final String id;
    private final NamespacedKey key;
    private final ItemRef result;
    private final int amount;
    private final int width;
    private final int height;
    private final ItemRef[] cells;
    private final String[] shape;
    private final Map<Character, ItemRef> ingredients;

    JetpackRecipe(String id, NamespacedKey key, ItemRef result, int amount, int width, int height,
                  ItemRef[] cells, String[] shape, Map<Character, ItemRef> ingredients) {
        this.id = id;
        this.key = key;
        this.result = result;
        this.amount = amount;
        this.width = width;
        this.height = height;
        this.cells = cells;
        this.shape = shape;
        this.ingredients = ingredients;
    }

    /**
     * Checks every slot of a 2x2 or 3x3 crafting grid, at every position and mirrored, exactly like vanilla
     * shaped recipes, but also requires parts and jetpacks to be the real custom items.
     */
    public boolean matches(ItemStack[] matrix, ItemFactory items) {
        int size = (int) Math.round(Math.sqrt(matrix.length));
        if (size * size != matrix.length || width > size || height > size) {
            return false;
        }
        for (int offsetY = 0; offsetY <= size - height; offsetY++) {
            for (int offsetX = 0; offsetX <= size - width; offsetX++) {
                if (matchesAt(matrix, size, offsetX, offsetY, false, items)
                    || matchesAt(matrix, size, offsetX, offsetY, true, items)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean matchesAt(ItemStack[] matrix, int size, int offsetX, int offsetY, boolean mirrored, ItemFactory items) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                ItemStack stack = matrix[y * size + x];
                int recipeX = x - offsetX;
                int recipeY = y - offsetY;
                ItemRef expected = null;
                if (recipeX >= 0 && recipeX < width && recipeY >= 0 && recipeY < height) {
                    expected = cell(mirrored ? width - 1 - recipeX : recipeX, recipeY);
                }
                if (expected == null) {
                    if (stack != null && !stack.isEmpty()) {
                        return false;
                    }
                } else if (!items.matches(expected, stack)) {
                    return false;
                }
            }
        }
        return true;
    }

    public ItemRef cell(int x, int y) {
        return cells[y * width + x];
    }

    public String id() {
        return id;
    }

    public NamespacedKey key() {
        return key;
    }

    public ItemRef result() {
        return result;
    }

    public int amount() {
        return amount;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    String[] shape() {
        return shape.clone();
    }

    Map<Character, ItemRef> ingredients() {
        return ingredients;
    }
}

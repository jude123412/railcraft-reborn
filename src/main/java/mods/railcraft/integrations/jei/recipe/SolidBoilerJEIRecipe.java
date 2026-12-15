package mods.railcraft.integrations.jei.recipe;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

public record SolidBoilerJEIRecipe(FluidStack water, FluidStack steam, ItemStack fuel, int temperature) {
}

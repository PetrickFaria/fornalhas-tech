package br.com.petrick.fornalhastech.registry;
import br.com.petrick.fornalhastech.FornalhasTech;
import br.com.petrick.fornalhastech.menu.TechFurnaceMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
public class ModMenus {
 public static final DeferredRegister<MenuType<?>> TYPES=DeferredRegister.create(Registries.MENU,FornalhasTech.MODID);
 public static final DeferredHolder<MenuType<?>, MenuType<TechFurnaceMenu>> TECH_FURNACE=TYPES.register("tech_furnace",()->IMenuTypeExtension.create(TechFurnaceMenu::new));
}

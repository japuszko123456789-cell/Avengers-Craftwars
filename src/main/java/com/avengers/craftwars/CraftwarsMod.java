package com.avengers.craftwars;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(CraftwarsMod.ID)
public class CraftwarsMod {
    public static final String ID = "avengerscraftwars";

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    public static final RegistryObject<Item> SYRINGE = ITEMS.register("spider_syringe",
            () -> new SyringeItem(new Item.Properties().stacksTo(1), Hero.SPIDERMAN, false));
    public static final RegistryObject<Item> IRON_SYRINGE = ITEMS.register("ironman_syringe",
            () -> new SyringeItem(new Item.Properties().stacksTo(1), Hero.IRONMAN, false));
    public static final RegistryObject<Item> STRANGE_SYRINGE = ITEMS.register("doctorstrange_syringe",
            () -> new SyringeItem(new Item.Properties().stacksTo(1), Hero.DOCTOR_STRANGE, false));
    public static final RegistryObject<Item> HULK_SYRINGE = ITEMS.register("hulk_syringe",
            () -> new SyringeItem(new Item.Properties().stacksTo(1), Hero.HULK, false));
    public static final RegistryObject<Item> GROOT_SYRINGE = ITEMS.register("groot_syringe",
            () -> new SyringeItem(new Item.Properties().stacksTo(1), Hero.GROOT, false));
    public static final RegistryObject<Item> EMPTY_SYRINGE = ITEMS.register("empty_syringe",
            () -> new SyringeItem(new Item.Properties().stacksTo(1), Hero.SPIDERMAN, true));

    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("spiderman", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.avengerscraftwars.spiderman"))
            .icon(() -> new ItemStack(SYRINGE.get()))
            .displayItems((params, out) -> {
                out.accept(SYRINGE.get());
                out.accept(IRON_SYRINGE.get());
                out.accept(STRANGE_SYRINGE.get());
                out.accept(HULK_SYRINGE.get());
                out.accept(GROOT_SYRINGE.get());
                out.accept(EMPTY_SYRINGE.get());
            })
            .build());

    public CraftwarsMod() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        TABS.register(bus);
        Sounds.SOUNDS.register(bus);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, Settings.SPEC);
        Network.register();
        com.avengers.craftwars.roster.RosterMod.init(bus);
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> ClientSetup.registerConfigButton());
        MinecraftForge.EVENT_BUS.register(new ServerEvents());
    }
}

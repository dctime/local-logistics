package dev.locallogistics.compat;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.client.FaceScreen;
import dev.locallogistics.logic.Matcher;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

/** Items, fluids and chemicals dragged from JEI onto the send or receive list of a face. */
@JeiPlugin
public class JeiCompat implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return LocalLogistics.id("jei");
    }

    /** Set once JEI is up; only the development input test looks at it. */
    @Nullable
    public static IJeiRuntime runtime;

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(FaceScreen.class, screen -> screen.width <= 0 ? null : new IGuiProperties() {
            @Override
            public Class<? extends Screen> getScreenClass() {
                return FaceScreen.class;
            }

            @Override
            public int getGuiLeft() {
                return screen.left();
            }

            @Override
            public int getGuiTop() {
                return screen.top();
            }

            @Override
            public int getGuiXSize() {
                return FaceScreen.WIDTH;
            }

            @Override
            public int getGuiYSize() {
                return FaceScreen.HEIGHT;
            }

            @Override
            public int getScreenWidth() {
                return screen.width;
            }

            @Override
            public int getScreenHeight() {
                return screen.height;
            }
        });
        registration.addGuiScreenHandler(dev.locallogistics.client.EntryScreen.class, screen -> screen.width <= 0 ? null : new IGuiProperties() {
            @Override
            public Class<? extends Screen> getScreenClass() {
                return dev.locallogistics.client.EntryScreen.class;
            }

            @Override
            public int getGuiLeft() {
                return (screen.width - dev.locallogistics.client.EntryScreen.WIDTH) / 2;
            }

            @Override
            public int getGuiTop() {
                return (screen.height - dev.locallogistics.client.EntryScreen.HEIGHT) / 2;
            }

            @Override
            public int getGuiXSize() {
                return dev.locallogistics.client.EntryScreen.WIDTH;
            }

            @Override
            public int getGuiYSize() {
                return dev.locallogistics.client.EntryScreen.HEIGHT;
            }

            @Override
            public int getScreenWidth() {
                return screen.width;
            }

            @Override
            public int getScreenHeight() {
                return screen.height;
            }
        });
        registration.addGhostIngredientHandler(dev.locallogistics.client.EntryScreen.class, new IGhostIngredientHandler<>() {
            @Override
            public <I> List<Target<I>> getTargetsTyped(dev.locallogistics.client.EntryScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
                Rect2i area = screen.examplesArea();
                Object thing = ingredient.getIngredient();
                if (area == null || !(thing instanceof ItemStack || thing instanceof FluidStack)) {
                    return List.of();
                }
                return List.of(new Target<>() {
                    @Override
                    public Rect2i getArea() {
                        return area;
                    }

                    @Override
                    public void accept(I dropped) {
                        screen.addExample(dropped);
                    }
                });
            }

            @Override
            public void onComplete() {
            }
        });
        registration.addGhostIngredientHandler(FaceScreen.class, new IGhostIngredientHandler<>() {
            @Override
            public <I> List<Target<I>> getTargetsTyped(FaceScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
                Matcher matcher = matcher(ingredient.getIngredient());
                List<Target<I>> targets = new ArrayList<>();
                if (matcher == null) {
                    return targets;
                }
                for (boolean send : new boolean[]{true, false}) {
                    Rect2i area = screen.listArea(send);
                    targets.add(new Target<>() {
                        @Override
                        public Rect2i getArea() {
                            return area;
                        }

                        @Override
                        public void accept(I dropped) {
                            screen.add(send, matcher);
                        }
                    });
                }
                return targets;
            }

            @Override
            public void onComplete() {
            }
        });
    }

    @Nullable
    private static Matcher matcher(Object ingredient) {
        if (ingredient instanceof ItemStack stack && !stack.isEmpty()) {
            return Matcher.item(stack);
        }
        if (ingredient instanceof FluidStack stack && !stack.isEmpty()) {
            return Matcher.fluid(stack.getFluid());
        }
        if (Mods.MEKANISM) {
            ResourceLocation chemical = ChemicalCompat.idOf(ingredient);
            if (chemical != null) {
                return Matcher.chemical(chemical);
            }
        }
        return null;
    }
}

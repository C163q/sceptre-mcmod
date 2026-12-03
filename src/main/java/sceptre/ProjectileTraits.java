package sceptre;

import com.mojang.serialization.Codec;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipProvider;

record ProjectileTraits(Map<Trait, Integer> levels) implements TooltipProvider {
    enum Trait implements StringRepresentable {
        POWER("power", true),
        PUNCH("punch", true),
        PROPULSION("propulsion", true),
        PRECISION("precision", true);

        private final String id;
        private final boolean positiveIsBeneficial;

        Trait(String id, boolean positiveIsBeneficial) {
            this.id = id;
            this.positiveIsBeneficial = positiveIsBeneficial;
        }

        @Override
        public String getSerializedName() {
            return id;
        }

        Component tooltip(int level) {
            boolean beneficial = (level > 0) == positiveIsBeneficial;
            return Component.translatable("trait.sceptre." + id, Integer.toString(level))
                    .withStyle(beneficial ? ChatFormatting.GRAY : ChatFormatting.RED);
        }
    }

    static final ProjectileTraits EMPTY = new ProjectileTraits(Map.of());
    static final Codec<ProjectileTraits> CODEC = Codec.unboundedMap(StringRepresentable.fromEnum(Trait::values), Codec.INT)
            .xmap(ProjectileTraits::new, ProjectileTraits::levels);

    ProjectileTraits {
        levels = Map.copyOf(levels);
    }

    float baseDamage() {
        return Math.max(0.0F, 1.0F + 0.5F * levels.getOrDefault(Trait.POWER, 0));
    }

    float launchSpeed() {
        int level = levels.getOrDefault(Trait.PROPULSION, 0);
        // Midpoint at level 5, with level 0 at the snowball's speed of 1.5.
        return (float) (5.0 / (1.0 + Math.pow(7.0 / 3.0, 1.0 - level / 5.0)));
    }

    float launchSpread() {
        int level = levels.getOrDefault(Trait.PRECISION, 0);
        // The negative branch approaches 4 with the same slope at zero as the positive branch.
        if (level < 0) return (float) (4.0 - 3.0 * Math.pow(2.0, level / 15.0));
        return (float) Math.pow(2.0, level / -5.0);
    }

    @Override
    public void addToTooltip(Item.TooltipContext context, Consumer<Component> lines, TooltipFlag flags,
                             DataComponentGetter components) {
        for (Trait trait : Trait.values()) {
            int level = levels.getOrDefault(trait, 0);
            if (level != 0) lines.accept(trait.tooltip(level));
        }
    }
}

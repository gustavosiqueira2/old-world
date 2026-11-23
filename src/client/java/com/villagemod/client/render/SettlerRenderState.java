package com.villagemod.client.render;

import com.villagemod.core.village.SettlerKind;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

// Os dados que o desenho do morador precisa, além dos de qualquer humanoide (pose, braços...).
// O renderizador copia o tipo e a variante da entidade para cá a cada quadro.
public class SettlerRenderState extends HumanoidRenderState {
    public SettlerKind kind = SettlerKind.MAN;
    public int variant = 0;
}

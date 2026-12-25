package bbsm;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Opens the settings from the mod list. Only loaded if Mod Menu is installed. */
public final class ModMenuButton implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> new SettingsScreen(GlaciteGuide.instance, parent);
	}
}
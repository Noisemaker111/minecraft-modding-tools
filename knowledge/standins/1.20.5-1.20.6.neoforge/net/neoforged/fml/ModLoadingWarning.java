package mmt.standin.net.neoforged.fml;

import java.util.Arrays;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.i18n.FMLTranslations;
import net.neoforged.neoforgespi.language.IModInfo;

/** FancyModLoader 3.0.18's loading warning on 3.0.45's issue list, formatter and affected mod metadata. */
public class ModLoadingWarning {
    private final ModLoadingIssue issue;

    public ModLoadingWarning(IModInfo mod, String translationKey, Object... arguments) {
        issue = new ModLoadingIssue(ModLoadingIssue.Severity.WARNING, translationKey, Arrays.asList(arguments),
            null, null, null, mod);
    }

    public String formatToString() {
        return FMLTranslations.translateIssue(issue);
    }

    /** The loader adapter may be packaged in a different module from this shared warning type. */
    public final ModLoadingIssue loadingIssue() {
        return issue;
    }
}

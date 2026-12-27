using System.Globalization;
using System.Text.Json.Nodes;

using CrestCore.Contracts;
using CrestCore.Domain;

namespace CrestCore.Application;

/// Android's schema 1 workspace document. Translate at the archive boundary
/// so the usual folder, identity, tab and split validation still runs.
internal static class AndroidWorkspaceDocument {
    #region Static Variables

    private static readonly IReadOnlyDictionary<string, TabPlacement> Placements = new Dictionary<string, TabPlacement> {
        ["Open"] = TabPlacement.Current,
        ["Pinned"] = TabPlacement.Pinned,
        ["Saved"] = TabPlacement.Saved
    };

    #endregion

    #region Actions - Reading

    public static IReadOnlyList<BrowserDataSpace> Read(BrowserDataValue document) {
        if (document.Integer("schema") != 1 || IsPrivate(document)) throw BrowserDataValue.Invalid();
        var spaces = document.Items("spaces").Select(Space).ToArray();
        if (spaces.Length is 0 or > SessionState.MaximumSpaces) throw BrowserDataValue.Invalid();
        return spaces;
    }

    private static bool IsPrivate(BrowserDataValue value) =>
        value.OptionalFlag("privateMode") is true || value.OptionalFlag("isPrivate") is true;

    private static BrowserDataSpace Space(BrowserDataValue space) {
        if (IsPrivate(space)) throw BrowserDataValue.Invalid();
        var look = space.Nested("look");
        var accent = SpaceAccent.Nearest(Color(look, "accent") ?? throw BrowserDataValue.Invalid());
        var colors = BrowserDataValue.Array(look.Object["colors"]).Select(BrowserDataValue.NumberOf).Select(Rgb).ToArray();
        if (colors.Length is 0 or > 5) throw BrowserDataValue.Invalid();
        var branding = accent.House with {
            Colors = new(colors),
            ColorGradients = null,
            HasCustomAppearance = true,
            ThemeMode = colors.Length > 1 ? SpaceThemeMode.Gradient : SpaceThemeMode.Banner
        };
        var styles = space.OptionalNested("splitStyles")?.Object ?? [];
        return new(SpaceCustomization.Resolved(space.Text("name")), "globe", accent, branding,
            [.. space.Items("folders").Select(Folder)],
            [.. space.Items("tabs").Select(Tab)], [.. styles.Select(Split)], [], [], StoredSessionCodec.DefaultBrowsingPreferences, null);
    }

    private static BrowserDataFolder Folder(BrowserDataValue folder) {
        var placement = Placement(folder);
        if (!placement.HoldsFolders) throw BrowserDataValue.Invalid();
        var title = ImportText.Title(folder.Text("name"), FolderState.UntitledTitle);
        return new(folder.Identity("id"), placement, title, Symbol(folder) ?? "folder.fill",
            Color(folder, "tint") ?? FolderState.DefaultColor, folder.OptionalIdentity("parentId"),
            folder.OptionalFlag("expanded") is false, null, folder.OptionalFlag("isGroup") is true);
    }

    private static BrowserDataTab Tab(BrowserDataValue tab) {
        if (IsPrivate(tab)) throw BrowserDataValue.Invalid();
        var address = ImportAddress.Read(tab.Text("url")) ?? throw BrowserDataValue.Invalid();
        var saved = tab.OptionalText("root") is { } root ? (ImportAddress.Read(root) ?? throw BrowserDataValue.Invalid()).Spelling : null;
        // A site can set an arbitrarily long title. Keep the rest of the
        // workspace writable and never split a grapheme when shortening it.
        var title = new StringInfo(ImportText.Title(tab.OptionalText("alias") ?? tab.Text("title"), address.Host));
        string kept = title.LengthInTextElements > BrowserTab.MaximumTitleLength
            ? title.SubstringByTextElements(0, BrowserTab.MaximumTitleLength) : title.String;
        return new(tab.Identity("id"), kept, null,
            address.Spelling, saved, Symbol(tab) ?? "globe", Placement(tab), tab.OptionalIdentity("folderId"),
            tab.OptionalIdentity("splitId"), tab.Date("lastUsed"));
    }

    private static BrowserDataSplit Split(KeyValuePair<string, JsonNode?> entry) {
        var style = BrowserDataValue.Of(entry.Value);
        string? title = style.OptionalText("title")?.Trim();
        return new(Guid.ParseExact(entry.Key, "D"), string.IsNullOrEmpty(title) ? null : title, null, Symbol(style), null,
            Color(style, "tint"), null, style.OptionalFlag("collapsed") is true, null,
            IsCompact: null, CompactModifiedAt: null, IsCollapsedToIcons: false, IconCollapseModifiedAt: null);
    }

    private static TabPlacement Placement(BrowserDataValue value) =>
        Placements.TryGetValue(value.Text("placement"), out var placement) ? placement : throw BrowserDataValue.Invalid();

    private static string? Symbol(BrowserDataValue value) => EmojiIcon.Chosen(value.OptionalText("emoji"))?.Symbol;

    private static BrandColor? Color(BrowserDataValue value, string key) => value.OptionalNumber(key) is { } color ? Rgb(color) : null;

    private static BrandColor Rgb(double number) {
        if (number is < 0 or > 0xffffff || number != Math.Floor(number)) throw BrowserDataValue.Invalid();
        int rgb = (int)number;
        return new((rgb >> 16) / 255d, ((rgb >> 8) & 255) / 255d, (rgb & 255) / 255d);
    }

    #endregion
}

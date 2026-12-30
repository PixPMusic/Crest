using System.Text;
using System.Text.Json.Nodes;

using CrestCore.Contracts;
using CrestCore.Domain;

namespace CrestCore.Application;

/// One local edit or restoration of the Android web workspace. Native pages
/// and the Android view state live beside the checkpoint in the same file.
internal sealed class AndroidWorkspace {
    #region Variables

    private readonly SessionState session;

    #endregion

    #region Constructors

    internal AndroidWorkspace(ReadOnlySpan<byte> checkpoint, ReadOnlySpan<byte> changes) {
        var prior = checkpoint.IsEmpty ? null : StoredSessionCodec.DecodeSession(JsonNode.Parse(checkpoint)?["session"]);
        if (changes.IsEmpty) {
            session = prior ?? throw BrowserDataValue.Invalid();
            return;
        }

        var document = BrowserDataValue.Of(JsonNode.Parse(changes));
        var inputs = document.Items("spaces").ToArray();
        var ids = new SystemIdSource();
        var now = DateTimeOffset.UtcNow;
        var spaces = AndroidWorkspaceDocument.Read(document).Select((item, index) => {
            var id = inputs[index].Identity("id");
            var space = item.Materialize(ids, now, id);
            var old = prior?.Space(id);
            if (old is not null) space = space with { OwnProfileId = old.OwnProfileId };
            var separate = inputs[index].OptionalFlag("separatesPinnedTabs") is true;
            var chosen = old?.Settings.SeparatesPinnedTabsModifiedAt;
            return space.Configured(space.Settings with {
                SeparatesPinnedTabs = separate,
                SeparatesPinnedTabsModifiedAt = separate == (old?.Settings.SeparatesPinnedTabs ?? false)
                    ? chosen : SpaceSettings.Chosen(chosen, now)
            });
        }).ToArray();

        var primaries = spaces.Where((_, index) => inputs[index].OptionalIdentity("parentId") is null)
            .ToDictionary(space => space.Id);
        for (int index = 0; index < spaces.Length; index++) {
            if (inputs[index].OptionalIdentity("parentId") is not { } parent) continue;
            if (!primaries.TryGetValue(parent, out var primary)) throw BrowserDataValue.Invalid();
            var member = spaces[index] with { Membership = SpaceMembership.Joining(primary, now) };
            spaces[index] = member.Configured(GroupSetting.PinnedTabs.Copied(primary.Settings, member.Settings));
        }
        session = new(spaces, null, null, [], null);
    }

    #endregion

    #region Actions - Projection

    internal byte[] Checkpoint() => Encoding.UTF8.GetBytes(new JsonObject {
        ["session"] = StoredSessionCodec.EncodeStored(session)
    }.ToJsonString());

    internal byte[] Workspace() {
        var spaces = new JsonArray();
        foreach (var space in session.Spaces) {
            var item = BrowserDataSpace.From(space).Write();
            item["id"] = space.Id.ToString("D");
            item["parentID"] = space.Membership?.PrimaryId?.ToString("D");
            if (space.Membership?.PrimaryId is null && space.Settings.SeparatesPinnedTabs) item["separatesPinnedTabs"] = true;
            spaces.Add((JsonNode)item);
        }
        return Encoding.UTF8.GetBytes(spaces.ToJsonString());
    }

    #endregion
}

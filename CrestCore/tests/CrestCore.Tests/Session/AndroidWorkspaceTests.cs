using System.Text;
using System.Text.Json.Nodes;

using CrestCore.Application;
using CrestCore.Contracts;
using CrestCore.Domain;

using Xunit;

namespace CrestCore.Tests;

public sealed class AndroidWorkspaceTests {
    #region Actions - Persistence

    [Fact]
    public void OnlyTheNamedSubSpaceSharesThePrimaryProfileAndPrivateEditsAreRefused() {
        var primary = Guid.NewGuid();
        var child = Guid.NewGuid();
        var other = Guid.NewGuid();
        var tab = Guid.NewGuid();
        string title = new('a', BrowserTab.MaximumTitleLength + 1);
        string edits = $$"""
            {"schema":1,"spaces":[
              {"id":"{{primary}}","name":"Work","look":{"accent":123,"colors":[123]},"folders":[],"tabs":[]},
              {"id":"{{child}}","parentId":"{{primary}}","name":"Project","look":{"accent":123,"colors":[123]},
               "folders":[],"tabs":[{"id":"{{tab}}","title":"{{title}}","url":"https://example.com/","placement":"Open","lastUsed":1750000000000}]},
              {"id":"{{other}}","name":"  ","look":{"accent":123,"colors":[123]},"folders":[],"tabs":[]}
            ]}
            """;

        var first = new AndroidWorkspace([], Encoding.UTF8.GetBytes(edits));
        var second = new AndroidWorkspace(first.Checkpoint(), Encoding.UTF8.GetBytes(edits));
        var restored = new AndroidWorkspace(second.Checkpoint(), []);
        var before = StoredSessionCodec.DecodeSession(JsonNode.Parse(first.Checkpoint())!["session"]);
        var after = StoredSessionCodec.DecodeSession(JsonNode.Parse(restored.Checkpoint())!["session"]);
        var profile = after.Space(primary)!.ProfileId;
        Assert.Equal(before.Space(primary)!.ProfileId, profile);
        Assert.Equal(profile, after.Space(child)!.ProfileId);
        Assert.NotEqual(profile, after.Space(other)!.ProfileId);
        Assert.Equal(SpaceCustomization.UntitledName, after.Space(other)!.Settings.Name);
        var page = Assert.Single(after.Space(child)!.Tabs);
        Assert.Equal(tab, page.Id);
        Assert.Equal(BrowserTab.MaximumTitleLength, page.Title.Length);

        var input = JsonNode.Parse(edits)!;
        input["spaces"]![1]!["privateMode"] = true;
        Assert.IsType<ArchiveInvalid>(Assert.Throws<Rejected>(() =>
            new AndroidWorkspace(first.Checkpoint(), Encoding.UTF8.GetBytes(input.ToJsonString()))).Rejection);
    }

    [Fact]
    public void SharedPinsAndTheGroupChoiceSurviveAndroidCheckpoints() {
        var primary = Guid.NewGuid();
        var child = Guid.NewGuid();
        var pin = Guid.NewGuid();
        var local = Guid.NewGuid();
        string edits = $$"""
            {"schema":1,"spaces":[
              {"id":"{{primary}}","name":"Work","look":{"accent":123,"colors":[123]},"folders":[],
               "tabs":[{"id":"{{pin}}","title":"Work","url":"https://work.example/","placement":"Pinned","lastUsed":1750000000000}]},
              {"id":"{{child}}","parentId":"{{primary}}","name":"Client","look":{"accent":123,"colors":[123]},"folders":[],
               "tabs":[{"id":"{{local}}","title":"Client","url":"https://client.example/","placement":"Pinned","lastUsed":1750000000000}]}
            ]}
            """;
        var input = JsonNode.Parse(edits)!;
        byte[] checkpoint = [];
        foreach (var separate in new[] { false, true, false }) {
            input["spaces"]![0]!["separatesPinnedTabs"] = separate;
            checkpoint = new AndroidWorkspace(checkpoint, Encoding.UTF8.GetBytes(input.ToJsonString())).Checkpoint();
            var restored = new AndroidWorkspace(checkpoint, []);
            var state = StoredSessionCodec.DecodeSession(JsonNode.Parse(restored.Checkpoint())!["session"]);
            Assert.Equal(separate ? local : pin, Assert.Single(state.ViewedSpace(child)!.Tabs).Id);
            Assert.Equal(local, Assert.Single(state.Space(child)!.Tabs).Id);
            Assert.Equal(separate, JsonNode.Parse(restored.Workspace())![0]!["separatesPinnedTabs"]?.GetValue<bool>() ?? false);
        }
    }

    #endregion
}

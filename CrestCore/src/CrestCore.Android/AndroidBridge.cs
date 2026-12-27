using System.Runtime.InteropServices;
using System.Text;

using CrestCore.Application;
using CrestCore.Contracts;

namespace CrestCore.Android;

/// Each operation returns two length-prefixed UTF-8 buffers owned by JNI.
internal static class AndroidBridge {
    #region Actions - Workspace

    [UnmanagedCallersOnly(EntryPoint = "crest_android_commit")]
    public static unsafe byte* Commit(byte* state, int stateLength, byte* edit, int editLength) {
        try {
            var workspace = new AndroidWorkspace(new ReadOnlySpan<byte>(state, stateLength), new ReadOnlySpan<byte>(edit, editLength));
            return Result(workspace.Checkpoint(), workspace.Workspace());
        } catch (Exception) {
            // A managed exception cannot cross the native boundary.
            return null;
        }
    }

    #endregion

    #region Actions - Sharing

    [UnmanagedCallersOnly(EntryPoint = "crest_android_copy_link")]
    public static unsafe byte* CopyLink(byte* address, int length, byte* title, int titleLength, int clean) {
        try {
            string url = Encoding.UTF8.GetString(address, length);
            var link = CopiedLink.Of(clean == 0 ? url : new LinkToCopy(url).Cleaned(),
                titleLength == 0 ? null : Encoding.UTF8.GetString(title, titleLength));
            return Result(Encoding.UTF8.GetBytes(link.CleanedUrl), Encoding.UTF8.GetBytes(link.Markdown));
        } catch (Exception) {
            return null;
        }
    }

    #endregion

    #region Actions - Buffers

    private static unsafe byte* Result(byte[] first, byte[] second) {
        int size = checked(8 + first.Length + second.Length);
        byte* output = (byte*)NativeMemory.Alloc((nuint)size);
        var lengths = new Span<int>(output, 2);
        lengths[0] = first.Length;
        lengths[1] = second.Length;
        first.CopyTo(new Span<byte>(output + 8, first.Length));
        second.CopyTo(new Span<byte>(output + 8 + first.Length, second.Length));
        return output;
    }

    [UnmanagedCallersOnly(EntryPoint = "crest_android_free")]
    public static unsafe void Free(void* bytes) => NativeMemory.Free(bytes);

    #endregion
}

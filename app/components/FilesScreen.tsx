import { useRef, useState } from "react";
import { addFiles, filesSize, removeFile, useFiles } from "../lib/files";
import { PlusIcon, TrashIcon } from "./icons";
import { Back } from "./screens";
import { Row } from "./SettingsScreen";
import { PlayRow, toast, TrackRow } from "./ui";

/** Music files of your own, kept on this device. */
export default function FilesScreen() {
  const tracks = useFiles();
  const input = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const add = async (files: File[]) => {
    if (!files.length) return;
    setBusy(true);
    try {
      const { added, again, refused, full } = await addFiles(files);
      if (full) toast("There is no room left for more files");
      else if (refused.length) toast(`${added} added. This browser can’t play ${refused.length === 1 ? refused[0] : `${refused.length} files`}`);
      else if (!added && again) toast("Already here");
      else toast(added === 1 ? "1 song added" : `${added} songs added`);
    } catch {
      toast("The files could not be read");
    }
    setBusy(false);
  };
  return (
    <div className="screen">
      <Back />
      <h1>Your music files</h1>
      <p className="empty">Songs you add here keep playing when you lock your phone. They stay on this device and are never uploaded.</p>
      <input
        ref={input}
        type="file"
        accept="audio/*,.mp3,.m4a,.aac,.wav,.flac"
        multiple
        hidden
        aria-label="Music files"
        onChange={(e) => {
          void add([...(e.target.files ?? [])]);
          e.target.value = "";
        }}
      />
      <button type="button" className="pill primary" disabled={busy} onClick={() => input.current?.click()}>
        <PlusIcon size={20} /> {busy ? "Adding…" : "Add music files"}
      </button>
      {tracks.length > 0 && <PlayRow tracks={tracks} from="Your music files" />}
      <div className="list">
        {tracks.map((t) => (
          <TrackRow
            key={t.id}
            track={t}
            list={tracks}
            from="Your music files"
            extra={
              <button
                type="button"
                className="icon-btn"
                aria-label={`Remove ${t.title}`}
                onClick={() => confirm(`Remove ${t.title} from WUBZ? The file itself stays where you got it.`) && void removeFile(t.id).catch(() => toast("Could not remove it"))}
              >
                <TrashIcon />
              </button>
            }
          />
        ))}
      </div>
      <section className="settings">
        {tracks.length > 0 && <Row title="Space used" note={`${(filesSize() / 1e6).toFixed(0)} MB on this device. Clearing the browser’s data removes them, and backups don’t hold them.`} />}
        <Row title="Which files work" note="MP3, M4A and most others. Songs downloaded in Apple Music or Spotify are locked, so they can’t be added." />
        <Row title="And YouTube songs?" note="Phones pause YouTube’s player when the screen locks, and a website can’t change that. The play button on the lock screen may start them again. The Android app plays them with the screen off." />
      </section>
    </div>
  );
}

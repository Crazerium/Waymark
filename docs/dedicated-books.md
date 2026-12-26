# Books for dedicated servers

Waymark's default location is `config/waymark`. To opt in to a server-owned book, put its `book.json`, `chapters/` and `images/` in `config/waymark/dedicated/` on the dedicated server only. Install the same Waymark binary on both sides. Exclude the whole dedicated directory, world data and all backups from distributions, launcher sync and public repositories.

The physical server selects the dedicated directory at startup if it exists. An integrated server, including a world opened to LAN, always uses the normal location. Moving the files out of the protected directory into the normal location would create an ordinary book. Keep the original data private.

## Editing and progression

Use the in-game editor as a trusted operator with permission to run `/waymark` at level 2. Operators receive the editable document. Limit that permission to people who should have the entire book. Changes, saves, imports and uploads target the selected directory. Back it up before importing. Restart after changing directories. Use `/waymark reload` to re-read changes within the selected directory.

Regular players receive an index for locked chapters. A chapter opens when at least one of its quests is available or completed for the team. To lock a chapter behind a milestone, add the prerequisite to **every** independent root, including optional quests. Do not put secrets in chapter names or icons. The layout, titles, decorations and backgrounds of an opened chapter are public. Detailed quest cards unlock with progress. Console commands are removed from regular players' reward previews. A picture shared by multiple chapters is public as soon as one accessible chapter uses it.

Progress and reward checks stay on the server. Normal clients discard the network book and textures on disconnect. The player can still capture text or images displayed on their machine. This is distribution control, not DRM. Keep stable object IDs to preserve progress. Use separate backups of the world and the book before migrations.

## Checks

1. Join with a fresh non-operator. Confirm locked chapters show only an index entry and prerequisite.
2. Finish the prerequisite. Check the newly available cards, pictures and reward claims, including a reconnect.
3. Edit a future quest as an operator. Confirm that non-operators still have the limited view.
4. Disconnect, open a local world and confirm only locally authored chapters are available.

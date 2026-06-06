// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.CliException;
import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.Note;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

@Command(
        name = "note",
        description = "Manage secure notes.",
        subcommands = {
            NoteCommand.Add.class,
            NoteCommand.Get.class,
            NoteCommand.ListNotes.class,
            NoteCommand.Remove.class
        })
public final class NoteCommand {

    @Command(name = "add", description = "Add or replace a note. Text is read from the arguments or stdin.")
    public static final class Add extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Parameters(index = "2..*", paramLabel = "[text]", description = "Note text; omit to read from stdin")
        List<String> text;

        @Override
        protected Integer run() throws IOException {
            updateVault(vault -> {
                var env = requireEnvironment(vault, envName);
                String body;
                if (text != null && !text.isEmpty()) {
                    body = String.join(" ", text);
                } else {
                    try {
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = stdin().readLine()) != null) {
                            if (!sb.isEmpty()) {
                                sb.append('\n');
                            }
                            sb.append(line);
                        }
                        body = sb.toString();
                    } catch (IOException e) {
                        throw new CliException("could not read note text from stdin");
                    }
                }
                return vault.withEnvironment(env.withEntry(new Note(id, body)), now());
            });
            if (global.json) {
                json(Map.of("environment", envName, "note", id, "added", true));
            } else {
                info("Stored note '" + id + "' in '" + envName + "'");
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "get", description = "Print a note.")
    public static final class Get extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Override
        protected Integer run() throws IOException {
            try (UnlockedVault unlocked = openVault()) {
                Note note = requireEnvironment(unlocked.vault(), envName)
                        .entry(Note.class, id)
                        .orElseThrow(() -> new CliException(
                                "no note '" + id + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND));
                if (global.json) {
                    json(Map.of("note", id, "text", note.text()));
                } else {
                    out().println(note.text());
                }
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "list", description = "List note ids in an environment.")
    public static final class ListNotes extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Override
        protected Integer run() throws IOException {
            try (UnlockedVault unlocked = openVault()) {
                List<Note> notes = requireEnvironment(unlocked.vault(), envName).entries(Note.class);
                if (global.json) {
                    json(notes.stream().map(Note::key).toList());
                } else if (notes.isEmpty()) {
                    info("No notes in '" + envName + "'");
                } else {
                    notes.forEach(n -> out().println(n.key()));
                }
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "rm", description = "Remove a note.")
    public static final class Remove extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Override
        protected Integer run() throws IOException {
            updateVault(vault -> {
                var env = requireEnvironment(vault, envName);
                if (env.entry(Note.class, id).isEmpty()) {
                    throw new CliException(
                            "no note '" + id + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND);
                }
                return vault.withEnvironment(env.withoutEntry(Note.class, id), now());
            });
            if (global.json) {
                json(Map.of("note", id, "removed", true));
            } else {
                info("Removed note '" + id + "'");
            }
            return ExitCodes.OK;
        }
    }
}

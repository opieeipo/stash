// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * An item stored inside an {@link Environment}. The {@code type} tag is part of the on-disk JSON
 * schema — never change existing tag names.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = EnvVar.class, name = "env"),
    @JsonSubTypes.Type(value = Credential.class, name = "cred"),
    @JsonSubTypes.Type(value = Note.class, name = "note"),
    @JsonSubTypes.Type(value = FileBlob.class, name = "file"),
    @JsonSubTypes.Type(value = SshKey.class, name = "ssh")
})
public sealed interface Entry permits EnvVar, Credential, Note, FileBlob, SshKey {

    /** Identifier, unique per concrete entry type within an environment. */
    String key();
}

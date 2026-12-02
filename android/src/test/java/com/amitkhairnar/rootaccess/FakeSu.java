package com.amitkhairnar.rootaccess;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/** Writes small shell scripts that stand in for su in tests. */
final class FakeSu {
    private FakeSu() {
    }

    /** A plain shell: runs whatever it reads on stdin, like a granted su. */
    static final String SHELL = "sh";

    /** Creates an executable script with the given body and returns its path. */
    static String script(String body) throws IOException {
        File file = File.createTempFile("fake-su", ".sh");
        file.deleteOnExit();
        FileWriter writer = new FileWriter(file);
        try {
            writer.write("#!/bin/sh\n" + body + "\n");
        } finally {
            writer.close();
        }
        if (!file.setExecutable(true)) {
            throw new IOException("could not make " + file + " executable");
        }
        return file.getAbsolutePath();
    }

    /** su that grants access: reports uid 0 for id, and ignores the command otherwise. */
    static String granting() throws IOException {
        return script("cat >/dev/null\necho 'uid=0(root) gid=0(root)'\necho 0");
    }

    /** su that denies access without reading the command, like Magisk on "Deny". */
    static String denying() throws IOException {
        return script("echo 'Permission denied' >&2\nexit 1");
    }
}

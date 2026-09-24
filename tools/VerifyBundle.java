import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import java.util.jar.*;

/** Verify every payload entry, including unsigned additions to a signed AAB. */
class VerifyBundle {
    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !args[1].matches("[A-Fa-f0-9]{64}"))
            throw new IllegalArgumentException("bundle and expected certificate required");
        var names = new HashSet<String>();
        int count = 0;
        try (var jar = new JarFile(args[0], true)) {
            for (var entries = jar.entries(); entries.hasMoreElements();) {
                var entry = entries.nextElement();
                if (!names.add(entry.getName())) throw new SecurityException("Duplicate entry");
                if (entry.isDirectory()) continue;
                try (var input = jar.getInputStream(entry)) {
                    input.transferTo(OutputStream.nullOutputStream());
                }
                String name = entry.getName().toUpperCase(Locale.ROOT);
                if (name.equals("META-INF/MANIFEST.MF") ||
                    name.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)")) continue;
                var signers = entry.getCodeSigners();
                if (signers == null || signers.length != 1)
                    throw new SecurityException("Payload entry must have exactly one signer");
                var certificate = (X509Certificate) signers[0].getSignerCertPath().getCertificates().get(0);
                certificate.checkValidity();
                String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
                if (!sha.equalsIgnoreCase(args[1])) throw new SecurityException("Unexpected signer");
                count++;
            }
        }
        if (count == 0) throw new SecurityException("Empty payload");
        System.out.println("Verified signed payload entries: " + count);
    }
}

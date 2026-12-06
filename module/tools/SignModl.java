import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertPath;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Signs an Ignition module (.modl) the way Inductive Automation's module-signer does
 * (github.com/inductiveautomation/module-signer, ModuleSigner.java), using only the JDK:
 *  - every non-directory entry is signed with SHA256withRSA over its full bytes;
 *  - signatures go in "signatures.properties" at the zip root, key "/" + entry name, value the
 *    standard Base64 signature (java.util.Properties format);
 *  - the certificate chain goes in "certificates.p7b" (PKCS#7, PEM text as in IA's own modules);
 *  - all original entries are kept as they are.
 * Then it re-reads the signed file and verifies every signature against the certificate in it.
 *
 * Run (Java 11+ runs a single source file directly):
 *   java SignModl.java <in.modl> <out.modl> <keystore.p12> <alias> <password> [chain-out.p7b]
 */
public class SignModl {
    private static final String SIGS = "signatures.properties";
    private static final String CERTS = "certificates.p7b";

    public static void main(String[] a) throws Exception {
        if (a.length < 5) {
            System.err.println("usage: java SignModl.java <in.modl> <out.modl> <keystore.p12> <alias> <password> [chain-out.p7b]");
            System.exit(2);
        }
        String in = a[0], out = a[1], ksPath = a[2], alias = a[3];
        char[] pw = a[4].toCharArray();

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream s = new FileInputStream(ksPath)) {
            ks.load(s, pw);
        }
        PrivateKey key = (PrivateKey) ks.getKey(alias, pw);
        if (key == null || !"RSA".equalsIgnoreCase(key.getAlgorithm()))
            throw new IllegalStateException("no RSA private key for alias " + alias);
        Certificate[] chain = ks.getCertificateChain(alias);
        byte[] der = CertificateFactory.getInstance("X.509")
                .generateCertPath(Arrays.asList(chain)).getEncoded("PKCS7");
        // PEM text, like the certificates.p7b in Inductive Automation's own signed modules:
        // "-----BEGIN PKCS7-----", Base64 in 64-character lines, "-----END PKCS7-----", LF endings.
        String pem = "-----BEGIN PKCS7-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der)
                + "\n-----END PKCS7-----\n";
        byte[] p7b = pem.getBytes(StandardCharsets.US_ASCII);
        if (a.length > 5) {
            try (FileOutputStream f = new FileOutputStream(a[5])) {
                f.write(p7b);
            }
        }

        // read the unsigned module, in order (any old signature files are dropped)
        Map<String, byte[]> entries = new LinkedHashMap<>();
        List<String> dirs = new ArrayList<>();
        try (ZipInputStream z = new ZipInputStream(new FileInputStream(in))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (e.isDirectory()) dirs.add(e.getName());
                else if (!e.getName().equals(SIGS) && !e.getName().equals(CERTS)) entries.put(e.getName(), z.readAllBytes());
            }
        }

        Properties sigs = new Properties();
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initSign(key);
            s.update(e.getValue());
            sigs.put("/" + e.getKey(), Base64.getEncoder().encodeToString(s.sign()));
        }
        StringWriter sw = new StringWriter();
        sigs.store(sw, null);

        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out))) {
            for (String d : dirs) {
                z.putNextEntry(new ZipEntry(d));
                z.closeEntry();
            }
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
            z.putNextEntry(new ZipEntry(SIGS));
            z.write(sw.toString().getBytes(StandardCharsets.ISO_8859_1));   // what Properties.load reads
            z.closeEntry();
            z.putNextEntry(new ZipEntry(CERTS));
            z.write(p7b);
            z.closeEntry();
        }

        verify(out);
    }

    /** Re-read a signed module and check every entry's signature against its own certificate. */
    static void verify(String path) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        byte[] sigBytes = null, p7b = null;
        try (ZipInputStream z = new ZipInputStream(new FileInputStream(path))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (e.isDirectory()) continue;
                byte[] b = z.readAllBytes();
                if (e.getName().equals(SIGS)) sigBytes = b;
                else if (e.getName().equals(CERTS)) p7b = b;
                else entries.put(e.getName(), b);
            }
        }
        if (sigBytes == null || p7b == null) throw new IllegalStateException("not signed: " + path);
        CertPath cp = CertificateFactory.getInstance("X.509")
                .generateCertPath(new ByteArrayInputStream(p7b), "PKCS7");
        X509Certificate cert = (X509Certificate) cp.getCertificates().get(0);
        PublicKey pub = cert.getPublicKey();
        Properties sigs = new Properties();
        sigs.load(new ByteArrayInputStream(sigBytes));

        int ok = 0;
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String b64 = sigs.getProperty("/" + e.getKey());
            if (b64 == null) throw new IllegalStateException("no signature for " + e.getKey());
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initVerify(pub);
            s.update(e.getValue());
            if (!s.verify(Base64.getDecoder().decode(b64))) throw new IllegalStateException("BAD signature for " + e.getKey());
            ok++;
        }
        if (sigs.size() != entries.size())
            throw new IllegalStateException("signatures.properties has " + sigs.size() + " entries for " + entries.size() + " files");
        System.out.println("Signed and verified " + ok + " file(s): " + String.join(", ", entries.keySet()));
        System.out.println("Certificate: " + cert.getSubjectX500Principal().getName()
                + ", valid until " + cert.getNotAfter()
                + ", SHA-256 " + fingerprint(cert));
    }

    private static String fingerprint(X509Certificate c) throws Exception {
        byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(c.getEncoded());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i++) sb.append(i > 0 ? ":" : "").append(String.format("%02X", d[i]));
        return sb.toString();
    }
}

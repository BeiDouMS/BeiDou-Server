import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Private pipe for Local.ps1. No password on the command line or on disk. */
final class EncodePassword {
    public static void main(String[] args) throws Exception {
        var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        var encoder = new BCryptPasswordEncoder();
        var value = input.readLine();
        if (value == null || value.length() < 14 || value.length() > 20) {
            throw new IllegalArgumentException();
        }
        System.out.print(encoder.encode(value));
    }
}

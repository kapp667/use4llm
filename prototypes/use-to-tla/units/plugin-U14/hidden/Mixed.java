import java.nio.file.Path;
import java.util.Optional;
import org.tzi.use.tla.api.SpecFiles;
import org.tzi.use.tla.api.TlcRunOptions;
import org.tzi.use.tla.tlc.TlcRunner;

/** Runs TlcRunner.check on the files of Locked in the folder args[0] with the jar args[1], and prints the outcome. */
public class Mixed {
	public static void main(String[] args) {
		Path out = Path.of(args[0]);
		SpecFiles files = new SpecFiles(out.resolve("Locked.tla"), Optional.of(out.resolve("LockedAtomic.tla")), out.resolve("Locked.cfg"));
		System.out.println(TlcRunner.check(files, Path.of(args[1]), new TlcRunOptions(false, 120)));
	}
}

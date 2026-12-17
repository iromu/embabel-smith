import java.io.ByteArrayOutputStream;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.EnvironmentAccess;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.io.IOAccess;

public class ColdSmoke {

	static final String SCRIPT = """
			import sys
			print("hello from graalpy")
			print("argv-length:", len(sys.argv))
			""";

	public static void main(String[] args) throws Exception {
		long t0 = System.nanoTime();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		Context context = Context.newBuilder("python")
			.allowHostAccess(HostAccess.EXPLICIT)
			.allowHostClassLookup((name) -> false)
			.allowCreateThread(false)
			.allowNativeAccess(false)
			.allowCreateProcess(false)
			.allowEnvironmentAccess(EnvironmentAccess.NONE)
			.allowIO(IOAccess.NONE)
			.out(out)
			.err(out)
			.build();
		long t1 = System.nanoTime();
		context.eval(Source.newBuilder("python", SCRIPT, "smoke.py").build());
		long t2 = System.nanoTime();
		System.out.println("build " + (t1 - t0) / 1_000_000L + "ms, eval " + (t2 - t1) / 1_000_000L + "ms, total "
				+ (t2 - t0) / 1_000_000L + "ms");
		System.out.println("stdout: " + out.toString().replace("\n", " | ").trim());
		context.close(false);
	}

}

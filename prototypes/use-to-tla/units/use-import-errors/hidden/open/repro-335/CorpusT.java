import java.io.*; import java.util.*;
import org.tzi.use.uml.mm.*; import org.tzi.use.parser.use.USECompiler;
public class CorpusT { public static void main(String[] a) throws Exception {
 PrintStream real=System.out; int ok=0,no=0;
 for (String f: new String(System.in.readAllBytes(),"UTF-8").split("\0")) { if(f.isEmpty()) continue; StringWriter w=new StringWriter(); String r;
  System.setOut(new PrintStream(new ByteArrayOutputStream()));
  try(InputStream in=new FileInputStream(f)){ MModel m=USECompiler.compileSpecification(in,f,java.nio.file.Path.of(f).toUri(),new PrintWriter(w,true),new ModelFactory()); r=m==null?"REFUSED":"OK"; } catch(Throwable t){ r="THROW "+t.getClass(); }
  System.setOut(real); if(r.equals("OK")) ok++; else no++;
  System.out.println(r+" "+f); for (String l: w.toString().split("\n")) if(!l.isBlank()) System.out.println("  | "+l); }
 System.out.println(ok+" ok, "+no+" not"); } }

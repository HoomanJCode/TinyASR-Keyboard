package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;
/** Exact set cover over a small, pinned pack catalog. Prefer fewer packs, then fewer new bytes. */
final class PackPlanner {
 interface Entry{List<String> languages();long downloadBytes();}
 private final List<? extends Entry> entries;private List<Integer> best;private long bestBytes;
 PackPlanner(List<? extends Entry> e){entries=e;}
 List<Integer> solve(Collection<String> codes){best=null;bestBytes=Long.MAX_VALUE;visit(new LinkedHashSet<>(codes),new ArrayList<>(),0);if(best==null)throw new IllegalArgumentException("Uncovered speech language");return best;}
 private void visit(Set<String> left,List<Integer> chosen,long bytes){
  if(left.isEmpty()){if(best==null||chosen.size()<best.size()||chosen.size()==best.size()&&bytes<bestBytes){best=new ArrayList<>(chosen);bestBytes=bytes;}return;}
  if(best!=null&&chosen.size()>=best.size())return;
  List<Integer> few=null;
  for(String l:left){List<Integer> opts=new ArrayList<>();for(int i=0;i<entries.size();i++)if(entries.get(i).languages().contains(l))opts.add(i);if(few==null||opts.size()<few.size())few=opts;if(few.isEmpty())return;}
  few.sort(Comparator.comparingLong(i->entries.get(i).downloadBytes()));
  for(int i:few){Entry e=entries.get(i);Set<String> rest=new LinkedHashSet<>(left);rest.removeAll(e.languages());chosen.add(i);visit(rest,chosen,bytes+e.downloadBytes());chosen.remove(chosen.size()-1);}
 }
}

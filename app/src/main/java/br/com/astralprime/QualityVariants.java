package br.com.astralprime;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Selects at most one lower quality per step for the exact same channel name. */
final class QualityVariants {
    private static final Pattern MARKERS=Pattern.compile("\\b(?:full hd|4k|uhd|2160p|fhd|1080p|hd|720p|sd|480p|h ?26[45]|hevc)\\b");
    private QualityVariants() {}

    private static String normalized(String title){
        return Normalizer.normalize(title,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+"," ").trim();
    }

    private static int rank(String title){
        String name=" "+normalized(title)+" ";
        if(name.matches(".* (?:4k|uhd|2160p) .*"))return 4;
        if(name.matches(".* (?:full hd|fhd|1080p) .*"))return 3;
        if(name.matches(".* (?:hd|720p) .*"))return 2;
        if(name.matches(".* (?:sd|480p) .*"))return 1;
        return 0;
    }
    private static String family(String title){return MARKERS.matcher(normalized(title)).replaceAll(" ").trim().replaceAll(" +"," ");}

    static List<Item> lower(String id,String title,List<Item> catalog){
        if(title==null||rank(title)<2)return Collections.emptyList();
        String family=family(title);
        if(family.isEmpty())return Collections.emptyList();
        TreeMap<Integer,Item> ordered=new TreeMap<>(Collections.reverseOrder());
        for(Item item:catalog){
            if(item.name==null||item.id==null||item.id.equals(id))continue;
            int quality=rank(item.name);
            if(quality>0&&quality<rank(title)&&family.equals(family(item.name))&&!ordered.containsKey(quality))ordered.put(quality,item);
        }
        return new ArrayList<>(ordered.values());
    }
}

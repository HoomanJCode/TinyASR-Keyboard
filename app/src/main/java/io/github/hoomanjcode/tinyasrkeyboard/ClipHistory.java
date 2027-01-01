package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.ArrayList;

/** Main-thread, opt-in copies available to the visible keyboard. No disk, images or system history. */
final class ClipHistory {
    static final String KEY="recentHistory";
    static final long TTL=180000;
    static final class Item {
        final long time;
        final String value,label;
        Item(long time,String value,String label){this.time=time;this.value=value;this.label=label;}
    }
    private final ArrayList<Item> items=new ArrayList<>();
    private long clearedAt;
    static boolean fresh(long stamp,long now){
        return stamp>0&&stamp<=now&&now-stamp<TTL;
    }
    boolean canImport(long stamp,long now){
        return stamp>clearedAt&&fresh(stamp,now);
    }
    void remember(long stamp,String value,String label){
        if(value.length()>256||value.indexOf('\n')>=0||value.indexOf('\r')>=0||
                value.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT&&c!=0x200c&&c!=0x200d))return;
        if(RecentClip.privateValue(value)||ClipboardParts.hasPrivateLink(value)
                ||!ClipboardParts.extract(value).isEmpty())return;
        if(!items.isEmpty()&&items.get(0).time==stamp&&items.get(0).value.equals(value))return;
        for(Item item:items)if(item.value.equals(value)&&item.time>=stamp)return;
        items.removeIf(i->i.value.equals(value));
        int index=0;
        while(index<items.size()&&items.get(index).time>stamp)index++;
        items.add(index,new Item(stamp,value,label));
        if(items.size()>4)items.remove(items.size()-1);
    }
    long prune(long now){
        items.removeIf(i->i.time>now||now-i.time>=TTL);
        return items.isEmpty()?0:items.get(items.size()-1).time+TTL-now;
    }
    ArrayList<Item> matching(int type,long except){
        prune(System.currentTimeMillis());
        ArrayList<Item> result=new ArrayList<>();
        if(!KeyboardLogic.password(type))
            for(Item item:items)if(item.time!=except&&RecentClip.compatible(item.value,type))result.add(item);
        return result;
    }
    boolean contains(Item item){
        prune(System.currentTimeMillis());
        return items.contains(item);
    }
    void remove(Item item){items.remove(item);}
    void clear(){items.clear();clearedAt=System.currentTimeMillis();}
}

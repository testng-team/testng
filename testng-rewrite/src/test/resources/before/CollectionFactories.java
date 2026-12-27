package x;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.testng.collections.ListMultiMap;
import org.testng.collections.Lists;
import org.testng.collections.Maps;
import org.testng.collections.Sets;

class CollectionFactories {
  void lists(Collection<String> strings, String[] array) {
    List<String> empty = Lists.newArrayList();
    List<String> sized = Lists.newArrayList(10);
    List<String> copy = Lists.newArrayList(strings);
    List<String> one = Lists.newArrayList("a");
    List<String> several = Lists.newArrayList("a", "b");
    List<String> fromArray = Lists.newArrayList(array);
    List<String> linked = Lists.newLinkedList();
    List<String> linkedCopy = Lists.newLinkedList(strings);
    int size = Lists.<String>newArrayList().size();
  }

  String typeArguments() {
    return Sets.<String>newConcurrentHashSet().iterator().next()
        + Maps.<String, String>synchronizedLinkedHashMap().keySet().iterator().next();
  }

  void maps(Map<String, String> strings) {
    Map<String, List<String>> empty = Maps.newHashMap();
    Map<String, String> copy = Maps.newHashMap(strings);
    Map<String, String> table = Maps.newHashtable();
    Map<String, String> concurrent = Maps.newConcurrentMap();
    Map<String, String> linked = Maps.newLinkedHashMap();
    ListMultiMap<String, String> stays = Maps.newListMultiMap();
  }

  void sets(Collection<String> strings) {
    Set<String> empty = Sets.newHashSet();
    Set<String> concurrent = Sets.newConcurrentHashSet();
    Set<String> copy = Sets.newHashSet(strings);
    Set<String> several = Sets.newHashSet("a", "b");
    Set<String> linked = Sets.newLinkedHashSet();
    Set<String> linkedCopy = Sets.newLinkedHashSet(strings);
  }
}

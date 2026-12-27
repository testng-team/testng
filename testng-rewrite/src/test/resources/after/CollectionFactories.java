package x;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import org.testng.collections.ListMultiMap;
import org.testng.collections.Maps;

class CollectionFactories {
  void lists(Collection<String> strings, String[] array) {
    List<String> empty = new ArrayList<>();
    List<String> sized = new ArrayList<>(10);
    List<String> copy = new ArrayList<>(strings);
    List<String> one = new ArrayList<>(Arrays.asList("a"));
    List<String> several = new ArrayList<>(Arrays.asList("a", "b"));
    List<String> fromArray = new ArrayList<>(Arrays.asList(array));
    List<String> linked = new LinkedList<>();
    List<String> linkedCopy = new LinkedList<>(strings);
    int size = new ArrayList<String>().size();
  }

  String typeArguments() {
    return ConcurrentHashMap.<String>newKeySet().iterator().next()
        + Collections.<String, String>synchronizedMap(new LinkedHashMap<>()).keySet().iterator().next();
  }

  void maps(Map<String, String> strings) {
    Map<String, List<String>> empty = new HashMap<>();
    Map<String, String> copy = new HashMap<>(strings);
    Map<String, String> table = new Hashtable<>();
    Map<String, String> concurrent = new ConcurrentHashMap<>();
    Map<String, String> linked = new LinkedHashMap<>();
    ListMultiMap<String, String> stays = Maps.newListMultiMap();
  }

  void sets(Collection<String> strings) {
    Set<String> empty = new HashSet<>();
    Set<String> concurrent = ConcurrentHashMap.newKeySet();
    Set<String> copy = new HashSet<>(strings);
    Set<String> several = new HashSet<>(Arrays.asList("a", "b"));
    Set<String> linked = new LinkedHashSet<>();
    Set<String> linkedCopy = new LinkedHashSet<>(strings);
  }
}

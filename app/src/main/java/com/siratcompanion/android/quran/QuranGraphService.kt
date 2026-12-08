package com.siratcompanion.android.quran

import android.content.Context
import com.siratcompanion.android.core.AppLogger
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Loads and queries the bundled Quran entity graph and its localized labels. */
object QuranGraphService {
    private const val TAG = "QuranGraphService"
    private const val GRAPH_PATH = "quran/quranic_entity_graph.json"
    @Volatile private var graph: QuranEntityGraph? = null
    @Volatile private var collectionLabels: Map<String, GraphCollectionI18n> = emptyMap()
    @Volatile private var prophetLabels: Map<String, String> = emptyMap()

    @Synchronized fun init(context: Context, language: String = "en"): Boolean = runCatching {
        graph = parseGraph(read(context, GRAPH_PATH))
        loadI18n(context, language)
        AppLogger.info(TAG, "Loaded Quran entity graph v${graph?.version ?: 0}")
        true
    }.onFailure { AppLogger.error(TAG, "Graph load failed: ${it.message}") }.getOrDefault(false)

    fun getAllCollections(): List<QuranCollection> = graph?.collections?.values?.toList().orEmpty()
    fun getAllProphets(): List<QuranProphet> = graph?.prophets?.values?.sortedBy { it.name.lowercase(Locale.ROOT) }.orEmpty()
    fun getDuaIdsForCollection(id:String):List<String> = graph?.collections?.get(id)?.duaIds.orEmpty()
    fun getDuaIdsForProphet(id:String):List<String> = graph?.prophets?.get(id)?.duaIds.orEmpty()
    fun getRelatedDuaIds(id:String):List<String> = graph?.duas?.get(id)?.relatedDuaIds.orEmpty()
    fun getCollectionIdsForDua(id:String):List<String> = graph?.duas?.get(id)?.collectionIds.orEmpty()
    fun getCollectionTitle(id:String):String = collectionLabels[id]?.title ?: graph?.collections?.get(id)?.title ?: id
    fun getCollectionDescription(id:String):String = collectionLabels[id]?.description.orEmpty()
    fun getProphetName(id:String):String = prophetLabels[id] ?: graph?.prophets?.get(id)?.name ?: id

    private fun loadI18n(context:Context, language:String) {
        val candidates = listOf("quran/i18n/quran_graph_$language.json", "quran/i18n/quran_graph_en.json")
        val obj = candidates.firstNotNullOfOrNull { path -> runCatching { JSONObject(read(context,path)) }.getOrNull() }
        if (obj == null) { collectionLabels=emptyMap(); prophetLabels=emptyMap(); return }
        collectionLabels = objectMap(obj.optJSONObject("collections")) { id,v -> GraphCollectionI18n(v.optString("title",id),v.optString("description","")) }
        prophetLabels = objectMap(obj.optJSONObject("prophets")) { id,v -> v.optString("name",id) }
    }

    private fun parseGraph(text:String):QuranEntityGraph {
        val root=JSONObject(text)
        return QuranEntityGraph(root.optInt("version",1),
            objectMap(root.optJSONObject("collections")) { id,v -> QuranCollection(id,v.optString("title",id),strings(v.optJSONArray("dua_ids"))) },
            objectMap(root.optJSONObject("duas")) { id,v -> QuranDuaNode(id,strings(v.optJSONArray("collection_ids")),strings(v.optJSONArray("prophet_ids")),strings(v.optJSONArray("related_dua_ids"))) },
            objectMap(root.optJSONObject("prophets")) { id,v -> QuranProphet(id,v.optString("name",id),strings(v.optJSONArray("dua_ids")),strings(v.optJSONArray("collection_ids"))) })
    }

    private fun read(context:Context,path:String)=context.assets.open(path).bufferedReader(Charsets.UTF_8).use{it.readText()}
    private fun strings(a:JSONArray?):List<String> = if(a==null) emptyList() else buildList { for(i in 0 until a.length()) a.optString(i).takeIf(String::isNotBlank)?.let(::add) }
    private fun <T> objectMap(o:JSONObject?, transform:(String,JSONObject)->T):Map<String,T> {
        if(o==null) return emptyMap(); val result=linkedMapOf<String,T>(); val keys=o.keys()
        while(keys.hasNext()){ val id=keys.next(); val value=o.optJSONObject(id)?:continue; result[id]=transform(id,value) }
        return result
    }
}

package com.siratcompanion.android.quran

data class QuranCollection(val id:String,val title:String,val duaIds:List<String>)
data class QuranDuaNode(val id:String,val collectionIds:List<String>,val prophetIds:List<String>,val relatedDuaIds:List<String>)
data class QuranProphet(val id:String,val name:String,val duaIds:List<String>,val collectionIds:List<String>)
data class GraphCollectionI18n(val title:String,val description:String)
data class QuranEntityGraph(val version:Int,val collections:Map<String,QuranCollection>,val duas:Map<String,QuranDuaNode>,val prophets:Map<String,QuranProphet>)

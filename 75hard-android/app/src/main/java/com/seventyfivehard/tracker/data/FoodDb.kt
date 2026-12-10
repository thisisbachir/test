package com.seventyfivehard.tracker.data

import android.content.Context
import com.seventyfivehard.tracker.domain.FoodItem
import com.seventyfivehard.tracker.domain.FoodSearch

/** The bundled food database (assets/foods/foods.tsv), loaded once on first use. Call off the main thread. */
object FoodDb {
    @Volatile private var foods: List<FoodItem>? = null

    fun all(context: Context): List<FoodItem> = foods ?: synchronized(this) {
        foods ?: context.assets.open("foods/foods.tsv").bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith("#") }.mapNotNull(FoodSearch::parseLine).toList()
        }.also { foods = it }
    }

    fun byId(context: Context, id: String): FoodItem? = all(context).firstOrNull { it.id == id }
}

fun CustomFood.toItem() = FoodItem(id, name, "My foods", per100, servingGrams, servingName, mine = true)

package bd

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun productUnitToString(unit: ProductUnit): String = unit.name

    @TypeConverter
    fun stringToProductUnit(value: String): ProductUnit =
        ProductUnit.valueOf(value)
}

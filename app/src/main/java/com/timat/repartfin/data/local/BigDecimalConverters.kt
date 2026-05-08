package com.timat.repartfin.data.local

import androidx.room.TypeConverter
import java.math.BigDecimal

class BigDecimalConverters {
    @TypeConverter
    fun fromString(value: String): BigDecimal = value.toBigDecimal()

    @TypeConverter
    fun toString(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()
}

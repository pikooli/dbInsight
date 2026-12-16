data class Cell(val row:Int,val col:Int)
data class Cells(val anchor:Cell,val end:Cell=anchor) {
    val rows=minOf(anchor.row,end.row)..maxOf(anchor.row,end.row)
    val cols=minOf(anchor.col,end.col)..maxOf(anchor.col,end.col)
    operator fun contains(cell:Cell)=cell.row in rows && cell.col in cols

    fun text(columns:List<String>,data:List<List<String?>>,header:Boolean=false):String {
        if(!header && anchor==end) return data[end.row][end.col].orEmpty()
        fun line(row:List<String?>)=cols.joinToString("\t") {
            val value=row[it].orEmpty()
            if(value.any { c -> c in "\t\r\n\"" }) "\""+value.replace("\"","\"\"")+"\"" else value
        }
        return buildList {
            if(header) add(line(columns))
            rows.forEach { add(line(data[it])) }
        }.joinToString("\n")
    }
}

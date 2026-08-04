package house.rookery.beeswax

/**
 * Entry point. Total parser: never throws on any input — anything that fails
 * token grammar is preserved as plain text. All spans index into [Recipe.source],
 * which is the argument string verbatim.
 */
public object CooklangParser {

    public fun parse(source: String): Recipe {
        val frontMatter = FrontMatter.scan(source)
        val commentSpans = Comments.scan(source, frontMatter.bodyStart, source.length)
        val lines = Lines.split(source, frontMatter.bodyStart, source.length, commentSpans)
        val (sections, inlineMetadata) = BlockParser.parse(source, lines, commentSpans)
        return Recipe(source, frontMatter.entries + inlineMetadata, sections)
    }
}

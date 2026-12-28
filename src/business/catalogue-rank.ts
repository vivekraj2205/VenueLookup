import type { CatalogueCandidate, CatalogueMatch } from './account-enquiry.ts'

// Soft relevance only. No match can be invented, and unknown fit stays below confirmed fit.
// A semantic score is optional and accepted only as a complete finite bounded vector
// from the same candidate snapshot. All-invalid/partial scores use lexical fallback.
export function rankCatalogueCandidates(
  query: string, candidates: CatalogueCandidate[], semantic?: readonly number[],
): CatalogueMatch[] {
  const tokenize = (value: string) => new Set(value.toLowerCase().match(/[a-z]+/g) ?? [])
  const words = tokenize(query)
  const usable = semantic?.length === candidates.length &&
    semantic.every(value => Number.isFinite(value) && value >= -1 && value <= 1)
  return candidates.map(({ match, relevanceText }, index) => {
    const tokens = tokenize(relevanceText)
    const lexical = [...tokens].filter(word => words.has(word)).length / Math.max(1, tokens.size)
    const score = usable ? 0.85 * semantic![index] + 0.15 * lexical : lexical
    return { match, score, index }
  }).sort((a, b) => Number(a.match.needsConfirmation) - Number(b.match.needsConfirmation) ||
      b.score - a.score || a.index - b.index).slice(0, 5).map(row => row.match)
}

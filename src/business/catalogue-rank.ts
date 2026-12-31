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

// Only explicit contrast clauses are removed from the positive ranking text.
// They are NOT hard exclusions. A comma, semicolon, sentence boundary, or
// "but" ends the scope; relative/ambiguous requirements remain unchanged.
export function positiveRankingText(query: string): string {
  return query.replace(/\b(?:rather than|instead of|not an?\b|avoid an?\b)\s+[^,;.!?\n]+?(?=\s+but\b|[,;.!?\n]|$)/gi, ' ')
    .replace(/\s+/g, ' ').trim()
}

// Backend needsConfirmation covers capacity/catering. Budget uncertainty is
// separately represented by the applied cap without a current reviewed floor.
export function needsCatalogueConfirmation(match: CatalogueMatch): boolean {
  return match.needsConfirmation || (match.budgetLimitUsdCents != null && !match.budgetFloor)
}

/** Keep the two fit tiers independent. Never relax eligibility or infer fit. */
export function rankCatalogueSections(
  query: string, candidates: CatalogueCandidate[], semantic?: readonly number[],
): { matches: CatalogueMatch[]; uncertain: CatalogueMatch[] } {
  // A complete vector is required before splitting, to preserve the all-pool fallback.
  const usable = semantic?.length === candidates.length &&
    semantic.every(value => Number.isFinite(value) && value >= -1 && value <= 1)
  const positive = positiveRankingText(query)
  function tier(unknown: boolean, limit: number) {
    const selected = candidates.map((candidate, i) => ({ candidate, score: semantic?.[i] }))
      .filter(row => needsCatalogueConfirmation(row.candidate.match) === unknown)
    const originals = new Map(selected.map(row => [row.candidate.match.venueId, row.candidate.match]))
    return rankCatalogueCandidates(positive, selected.map(row => ({...row.candidate, match:{...row.candidate.match, needsConfirmation:unknown}})),
      usable ? selected.map(row => row.score!) : undefined).slice(0, limit).map(match=>originals.get(match.venueId)!)
  }
  return { matches: tier(false, 5), uncertain: tier(true, 2) }
}

// Keep the raw brief for independently validated numeric and calendar fields.
// For categorical intent and ranking, explicit contrast is not a positive signal.
// Scope is intentionally bounded by punctuation or "but"; numeric separators
// inside a number do not end a clause. No hard exclusion.
export function splitExplicitContrast(text: string): { positive: string; rejected: string[] } {
  const rejected: string[] = []
  const positive = text.replace(/\b(?:rather than|instead of|not an?\b|avoid an?\b)\s+((?:[^,;.!?\n]|(?<=\d)[,.](?=\d))+?)(?=\s+but\b|[;!?\n]|[,.](?!\d)|(?<!\d)[,.]|$)/gi, (_clause, idea: string) => {
    rejected.push(idea)
    return ' '
  })
  return { positive, rejected }
}

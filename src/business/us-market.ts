// Explicit location and money boundaries. No geographic inference from a legacy
// two-letter state field; state-only search is deliberate, never mixed markets.
export const usStates = {
  AL:'Alabama', AK:'Alaska', AZ:'Arizona', AR:'Arkansas', CA:'California', CO:'Colorado',
  CT:'Connecticut', DE:'Delaware', DC:'District of Columbia', FL:'Florida', GA:'Georgia',
  HI:'Hawaii', ID:'Idaho', IL:'Illinois', IN:'Indiana', IA:'Iowa', KS:'Kansas', KY:'Kentucky',
  LA:'Louisiana', ME:'Maine', MD:'Maryland', MA:'Massachusetts', MI:'Michigan', MN:'Minnesota',
  MS:'Mississippi', MO:'Missouri', MT:'Montana', NE:'Nebraska', NV:'Nevada', NH:'New Hampshire',
  NJ:'New Jersey', NM:'New Mexico', NY:'New York', NC:'North Carolina', ND:'North Dakota',
  OH:'Ohio', OK:'Oklahoma', OR:'Oregon', PA:'Pennsylvania', RI:'Rhode Island', SC:'South Carolina',
  SD:'South Dakota', TN:'Tennessee', TX:'Texas', UT:'Utah', VT:'Vermont', VA:'Virginia',
  WA:'Washington', WV:'West Virginia', WI:'Wisconsin', WY:'Wyoming',
} as const
export type UsState = keyof typeof usStates
export const isUsState = (value:unknown): value is UsState => typeof value === 'string' && Object.hasOwn(usStates,value)

export function explicitState(value:string):UsState|'' {
  const trimmed=value.trim()
  if(isUsState(trimmed))return trimmed
  return (Object.entries(usStates).find(([,name])=>name.toLowerCase()===trimmed.toLowerCase())?.[0] as UsState|undefined)??''
}
export const MAX_USD_CENTS=1_000_000_000
// No float multiplication or rounding. Accept only a decimal US-dollar amount.
export function usdCents(value:string):number|null{
  const amount=value.trim()
  if(!/^(?:\d{1,8}|\d{1,3}(?:,\d{3}){1,2})(?:\.\d{1,2})?$/.test(amount))return null
  const [whole,fraction='']=amount.replaceAll(',','').split('.')
  const cents=Number(whole)*100+Number(fraction.padEnd(2,'0'))
  return Number.isSafeInteger(cents)&&cents>=1&&cents<=MAX_USD_CENTS?cents:null
}
export function dollarsInput(cents:number):string{
  return (cents/100).toFixed(2)
}
export function formatUsdCents(cents:number):string{
  return new Intl.NumberFormat('en-US',{style:'currency',currency:'USD'}).format(cents/100)
}

export function oneOf<const Options extends readonly string[]>(options: Options, value: string | undefined): Options[number] | undefined {
  return options.find((option) => option === value);
}

export interface Pages<P> {
  limit: number;
  open(): Promise<P>;
}

export async function relay<P extends object, T extends object, R>(waiting: T[], pages: Pages<P>, run: (page: P, item: T, startNext: () => void) => Promise<R>): Promise<R[]> {
  const free: P[] = [];
  const busy = new Set<Promise<R>>();
  const results: Promise<R>[] = [];
  let opened = 0;
  const freePage = async (): Promise<P> => {
    while (free.length === 0 && opened === pages.limit) await Promise.race(busy);
    const page = free.pop();
    if (page !== undefined) return page;
    opened += 1;
    return pages.open();
  };
  while (waiting.length > 0) {
    const page = await freePage();
    const item = waiting.shift();
    if (item === undefined) break;
    let startNext: () => void = () => undefined;
    const nextMayStart = new Promise<void>((resolve) => {
      startNext = resolve;
    });
    const ended: Promise<R> = run(page, item, startNext).then((result) => {
      busy.delete(ended);
      free.push(page);
      return result;
    });
    ended.catch(() => undefined);
    busy.add(ended);
    results.push(ended);
    await Promise.race([nextMayStart, ended]);
  }
  return Promise.all(results);
}

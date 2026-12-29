const REUSE_WINDOW_MS = 60 * 60_000;

interface RememberedUpload<Result> {
  readonly result: Promise<Result>;
  readonly startedAt: number;
}

export class RememberedUploads<Result> {
  private readonly now: () => number;
  private readonly uploads = new WeakMap<File, RememberedUpload<Result>>();

  constructor(now: () => number) {
    this.now = now;
  }

  async upload(file: File, send: () => Promise<Result>): Promise<Result> {
    const known = this.uploads.get(file);
    if (known !== undefined && this.now() - known.startedAt < REUSE_WINDOW_MS) return known.result;
    const upload: RememberedUpload<Result> = { result: send(), startedAt: this.now() };
    this.uploads.set(file, upload);
    try {
      return await upload.result;
    } catch (error) {
      if (this.uploads.get(file) === upload) this.uploads.delete(file);
      throw error;
    }
  }

  forget(files: Iterable<File>): void {
    for (const file of files) this.uploads.delete(file);
  }
}

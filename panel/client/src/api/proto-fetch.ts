import { fromJsonString, toJson, type DescMessage, type MessageShape } from '@bufbuild/protobuf';
import { apiFetch, type ApiRequestOptions, type RequestMethod } from '@/api/api-fetch';
import { httpErrorOf } from '@/api/http-error';

type MutateMethod = Exclude<RequestMethod, 'GET'>;

interface ProtoFetchInit {
  method?: RequestMethod;
  body?: unknown;
  signal?: AbortSignal;
}

type ProtoSendOptions = Pick<ApiRequestOptions, 'rateLimitFeedback' | 'signal'>;

const HTTP_NOT_FOUND = 404;

export const READ_OPTS = { ignoreUnknownFields: true } as const;

export async function decodeProtoResponse<Desc extends DescMessage>(
  schema: Desc,
  res: Response,
): Promise<MessageShape<Desc>> {
  return fromJsonString(schema, await res.text(), READ_OPTS);
}

async function sendProtoRequest(path: string, init: ProtoFetchInit | undefined): Promise<Response> {
  return apiFetch(path, { method: init?.method ?? 'GET', body: init?.body, signal: init?.signal ?? null });
}

export async function protoFetch<Desc extends DescMessage>(
  schema: Desc,
  path: string,
  init?: ProtoFetchInit,
): Promise<MessageShape<Desc>> {
  const res = await sendProtoRequest(path, init);
  if (!res.ok) {
    throw await httpErrorOf(res);
  }
  return decodeProtoResponse(schema, res);
}

export async function protoFetchOrNull<Desc extends DescMessage>(
  schema: Desc,
  path: string,
  init?: ProtoFetchInit,
): Promise<MessageShape<Desc> | null> {
  const res = await sendProtoRequest(path, init);
  if (res.status === HTTP_NOT_FOUND) return null;
  if (!res.ok) {
    throw await httpErrorOf(res);
  }
  return decodeProtoResponse(schema, res);
}

export async function sendWithoutBody(method: MutateMethod, path: string): Promise<void> {
  const res = await apiFetch(path, { method });
  if (!res.ok) {
    throw await httpErrorOf(res);
  }
}

export async function protoSend<ReqDesc extends DescMessage, ResDesc extends DescMessage>(
  method: MutateMethod,
  path: string,
  reqSchema: ReqDesc,
  req: MessageShape<ReqDesc>,
  resSchema: ResDesc,
  options: ProtoSendOptions = {},
): Promise<MessageShape<ResDesc>> {
  const body = toJson(reqSchema, req);
  const res = await apiFetch(path, { ...options, method, body });
  if (!res.ok) {
    throw await httpErrorOf(res);
  }
  return decodeProtoResponse(resSchema, res);
}

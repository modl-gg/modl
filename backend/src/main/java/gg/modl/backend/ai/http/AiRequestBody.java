package gg.modl.backend.ai.http;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

public sealed interface AiRequestBody {
    record JsonBody(String json) implements AiRequestBody {
        @Override
        public String toString() {
            return "JsonBody[" + json.length() + " chars]";
        }
    }

    record MultipartBody(List<Part> parts) implements AiRequestBody {
        public MultipartBody {
            parts = List.copyOf(parts);
        }
    }

    record BinaryBody(String contentType, BinaryContent content) implements AiRequestBody {
    }

    sealed interface Part {
        String name();
    }

    record TextPart(String name, String value) implements Part {
        @Override
        public String toString() {
            return "TextPart[" + name + "]";
        }
    }

    record FilePart(String name, String fileName, String contentType, BinaryContent content) implements Part {
    }

    interface BinaryContent {
        long length();

        InputStream open() throws IOException;

        static BinaryContent of(byte[] bytes) {
            byte[] copy = bytes.clone();
            return new BinaryContent() {
                @Override
                public long length() {
                    return copy.length;
                }

                @Override
                public InputStream open() {
                    return new ByteArrayInputStream(copy);
                }

                @Override
                public String toString() {
                    return "BinaryContent[" + copy.length + " bytes]";
                }
            };
        }
    }
}

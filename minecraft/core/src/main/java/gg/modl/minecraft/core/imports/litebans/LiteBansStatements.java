package gg.modl.minecraft.core.imports.litebans;

import java.sql.PreparedStatement;
import java.sql.SQLException;

public interface LiteBansStatements extends AutoCloseable {
    PreparedStatement prepareStatement(String query) throws SQLException;

    @Override
    void close();
}

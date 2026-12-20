package org.stypox.dicio.skills.metrolist

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import com.google.protobuf.InvalidProtocolBufferException
import java.io.InputStream
import java.io.OutputStream

object SkillSettingsMetrolistSerializer : Serializer<SkillSettingsMetrolist> {
    override val defaultValue: SkillSettingsMetrolist = SkillSettingsMetrolist.getDefaultInstance()

    override suspend fun readFrom(input: InputStream): SkillSettingsMetrolist {
        try {
            return SkillSettingsMetrolist.parseFrom(input)
        } catch (exception: InvalidProtocolBufferException) {
            throw CorruptionException("Cannot read proto", exception)
        }
    }

    override suspend fun writeTo(t: SkillSettingsMetrolist, output: OutputStream) {
        t.writeTo(output)
    }
}

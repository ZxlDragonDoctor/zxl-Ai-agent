package com.zxl.zxlaiagent.artifact.answer;
import java.nio.*;
import java.nio.charset.*;
/** Immutable request data only; never a path or authority grant. */
public record FileArtifactInput(String document){
 public FileArtifactInput{bytes(document);}
 public byte[] utf8(){return bytes(document);}
 private static byte[] bytes(String value){try{if(value==null||value.isBlank()||value.indexOf('\0')>=0)throw new IllegalArgumentException();ByteBuffer encoded=StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(value));if(encoded.remaining()>8192)throw new IllegalArgumentException();byte[] result=new byte[encoded.remaining()];encoded.get(result);return result;}catch(CharacterCodingException|IllegalArgumentException invalid){throw new IllegalArgumentException("FILE_DOCUMENT_INVALID");}}
 @Override public String toString(){return "FileArtifactInput[document=REDACTED]";}
}

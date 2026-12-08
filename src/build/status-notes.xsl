<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/visuals/statusNotes.json ($notes, a URL) into status-notes.xml,
  which the plugin reads at runtime:

    <statusNotes propertyName="Status">
       <note status="New" letter="N" colour="#2E9E5B"/>
    </statusNotes>

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      exclude-result-prefixes="#all">
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="notes" as="xs:string" required="yes"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="parse-json(unparsed-text($notes))"/>
      <xsl:if test="not($config instance of map(*))
                    or not($config?propertyName instance of xs:string)
                    or normalize-space($config?propertyName) = ''
                    or not($config?notes instance of array(*))">
         <xsl:message terminate="yes">statusNotes.json: the file must be an object with a "propertyName" (text) and a "notes" array.</xsl:message>
      </xsl:if>
      <xsl:variable name="entries" select="$config?notes?*"/>

      <statusNotes propertyName="{normalize-space($config?propertyName)}">
         <xsl:for-each select="$entries">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of map(*))
                          or not(.?status instance of xs:string) or normalize-space(.?status) = ''
                          or not(.?letter instance of xs:string) or normalize-space(.?letter) = ''
                          or not(.?colour instance of xs:string)">
               <xsl:message terminate="yes">statusNotes.json: note <xsl:value-of select="$i"/> needs "status", "letter" and "colour" (all text).</xsl:message>
            </xsl:if>
            <xsl:variable name="status" select="normalize-space(.?status)"/>
            <xsl:if test="not(matches(.?colour, '^#[0-9A-Fa-f]{6}$'))">
               <xsl:message terminate="yes">statusNotes.json: note "<xsl:value-of select="$status"/>" has colour "<xsl:value-of select=".?colour"/>"; use a hex colour like #1F8A4C.</xsl:message>
            </xsl:if>
            <xsl:if test="count($entries[. instance of map(*)][lower-case(normalize-space(string(.?status))) = lower-case($status)]) gt 1">
               <xsl:message terminate="yes">statusNotes.json: more than one note is for status "<xsl:value-of select="$status"/>".</xsl:message>
            </xsl:if>
            <note status="{$status}" letter="{normalize-space(.?letter)}" colour="{upper-case(.?colour)}"/>
         </xsl:for-each>
      </statusNotes>
   </xsl:template>
</xsl:stylesheet>

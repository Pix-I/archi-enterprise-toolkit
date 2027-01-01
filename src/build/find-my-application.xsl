<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns the applications CSV ($applications, a URL: config/model/applications/applications.csv, or the file
  given with -Dapplications.file) and config/model/applications/find-my-application.json ($config, a URL)
  into applications.xml, which Application referential reads at runtime. The build puts it in the
  jar and in target/patterns-release/, next to rules.json, so Sync patterns brings it too:

    <applications file="applications.csv" suggestions="10" minScore="0.05">
       <application name="Customer Relationship Management" shortName="CRM" id="APP-001" category="Sales" status="Live">
          <shortDescription>Customers, contacts and sales.</shortDescription>
          <fullDescription>Keeps the customers, their contacts and ...</fullDescription>
          <field name="owner">Sales IT</field>
       </application>
    </applications>

  The CSV's first line names the columns (case and extra spaces ignored), by default:
    shortAppName,appName,appId,category,status,shortDescription,fullDescription
  The JSON file says which column holds what (every key optional):
    {
      "columns": {
        "name": "appName",                       the application's name, as its application component (needed)
        "shortName": "shortAppName",             its short name or acronym
        "id": "appId",                           its identifier
        "category": "category",
        "status": "status",
        "shortDescription": "shortDescription",  what it does, in a line
        "fullDescription": "fullDescription",    what it does, in full
        "backstage": "backstage"                 a Backstage reference, e.g. component:default/crm
      },
      "separator": "auto",                       ",", ";", "tab" or "auto" (the most frequent of them in the first line)
      "suggestions": 10,                         how many applications the window lists
      "minScore": 0.05                           the lowest score listed (0 to 1)
    }
  Only the name column and one of the descriptions are needed in the CSV; a column it lacks is
  empty. Any other column is kept as a field and shown in the window. Application referential
  matches the name, short name and both descriptions.

  A value can be quoted ("..."), with "" for a quote, to hold the separator or line breaks. A row
  without a name is skipped, and so is a second row with the same name (case and extra spaces
  ignored), with a warning. No CSV: the plugin is built without applications (a note says so).

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="config" as="xs:string" required="yes"/>
   <xsl:param name="applications" as="xs:string" required="yes"/>

   <xsl:variable name="fileName" select="replace(tokenize($applications, '/')[last()], '%20', ' ')"/>

   <!-- What each column holds, and its default name in the CSV -->
   <xsl:variable name="defaults" select="map {
         'name': 'appName', 'shortName': 'shortAppName', 'id': 'appId', 'category': 'category', 'status': 'status',
         'shortDescription': 'shortDescription', 'fullDescription': 'fullDescription', 'backstage': 'backstage' }"/>
   <!-- Written as attributes; the descriptions are elements -->
   <xsl:variable name="attributes" select="('shortName', 'id', 'category', 'status', 'backstage')"/>

   <xsl:template match="/">
      <xsl:variable name="settings" select="cfg:json($config)"/>
      <xsl:if test="not($settings instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: the file must be an object, e.g. { "columns": { "name": "appName" } }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="exists($settings?nameColumn) or exists($settings?definitionColumn) or exists($settings?backstageColumn)">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: nameColumn, definitionColumn and backstageColumn are gone (1.163.0): give the columns in "columns", e.g. "columns": { "name": "appName", "shortName": "shortAppName", "id": "appId", "category": "category", "status": "status", "shortDescription": "shortDescription", "fullDescription": "fullDescription" } (see sampleconfig/model/applications/find-my-application.json).</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="known" select="('columns', 'separator', 'suggestions', 'minScore')"/>
      <xsl:for-each select="map:keys($settings)[not(. = $known)]">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "<xsl:value-of select="."/>" is not a setting. Use <xsl:value-of select="$known" separator=", "/>.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:variable name="given" select="($settings?columns, map {})[1]"/>
      <xsl:if test="not($given instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "columns" must be an object naming the CSV's columns, e.g. { "name": "appName", "shortDescription": "shortDescription" }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="map:keys($given)">
         <xsl:if test="not(. = map:keys($defaults))">
            <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "columns" has "<xsl:value-of select="."/>", which is not something a column can hold. Use <xsl:value-of select="map:keys($defaults)" separator=", "/>.</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:if test="not($given(.) instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "columns" "<xsl:value-of select="."/>" must be a column's name (text).</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <!-- each role's column name, as compared -->
      <xsl:variable name="columns" select="map:merge(for $k in map:keys($defaults) return map { $k: f:key(($given($k), $defaults($k))[1]) })"/>
      <xsl:if test="exists($settings?separator) and not($settings?separator instance of xs:string)">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "separator" must be text.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="suggestions" select="($settings?suggestions, 10e0)[1]"/>
      <xsl:if test="not($suggestions instance of xs:double) or $suggestions lt 1 or $suggestions != floor($suggestions)">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "suggestions" must be a whole number of at least 1 (how many applications are listed), not <xsl:value-of select="$suggestions"/>.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="minScore" select="($settings?minScore, 0.05e0)[1]"/>
      <xsl:if test="not($minScore instance of xs:double) or $minScore lt 0 or $minScore gt 1">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "minScore" must be a number from 0 to 1, not <xsl:value-of select="$minScore"/>.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="separatorSetting" select="lower-case(normalize-space(($settings?separator, 'auto')[1]))"/>
      <xsl:if test="not($separatorSetting = (',', ';', 'tab', 'auto'))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "separator" must be ",", ";", "tab" or "auto", not "<xsl:value-of select="$separatorSetting"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>

      <applications file="{$fileName}" suggestions="{$suggestions}" minScore="{$minScore}">
         <xsl:choose>
            <xsl:when test="not(unparsed-text-available($applications, 'UTF-8'))">
               <xsl:call-template name="config-note"><xsl:with-param name="text">No applications CSV (<xsl:value-of select="$fileName"/>): Application referential has no applications. Put them in config/model/applications/applications.csv, or build with -Dapplications.file=&lt;your CSV&gt;.</xsl:with-param></xsl:call-template>
            </xsl:when>
            <xsl:otherwise>
               <xsl:variable name="text" select="replace(unparsed-text($applications, 'UTF-8'), '^&#xFEFF;', '')"/>
               <xsl:variable name="firstLine" select="tokenize($text, '\r?\n|\r')[1]"/>
               <xsl:variable name="separator" select="if ($separatorSetting = 'tab') then '&#9;'
                     else if ($separatorSetting != 'auto') then $separatorSetting
                     else (for $s in (',', ';', '&#9;') return $s)[string-length($firstLine) - string-length(replace($firstLine, ., '')) = max(for $c in (',', ';', '&#9;') return string-length($firstLine) - string-length(replace($firstLine, $c, '')))][1]"/>
               <xsl:variable name="rows" select="f:rows($text, $separator)[some $v in ?* satisfies normalize-space($v) != '']"/>
               <xsl:variable name="header" select="for $h in $rows[1]?* return f:key($h)"/>
               <!-- each role's position in the CSV (absent when the CSV lacks the column) -->
               <xsl:variable name="at" select="map:merge(for $k in map:keys($columns) return
                     for $i in index-of($header, $columns($k))[1] return map { $k: $i })"/>
               <xsl:if test="not(map:contains($at, 'name')) or not(map:contains($at, 'shortDescription') or map:contains($at, 'fullDescription'))">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$fileName"/>: the first line must name the columns, with at least "<xsl:value-of select="$columns?name"/>" and "<xsl:value-of select="$columns?shortDescription"/>" or "<xsl:value-of select="$columns?fullDescription"/>" ("columns" in find-my-application.json); it has <xsl:value-of select="for $h in $header return '&quot;' || $h || '&quot;'" separator=", "/> (separated by "<xsl:value-of select="if ($separator = '&#9;') then 'tab' else $separator"/>").</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:for-each select="map:keys($columns)[not(map:contains($at, .))]">
                  <xsl:sort select="."/>
                  <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$fileName"/> has no "<xsl:value-of select="$columns(current())"/>" column: every application's <xsl:value-of select="."/> is empty.</xsl:with-param></xsl:call-template>
               </xsl:for-each>
               <xsl:variable name="nameAt" select="$at?name"/>
               <xsl:variable name="names" select="for $row in $rows[position() gt 1] return f:key(f:cell($row, $nameAt))"/>
               <xsl:for-each select="$rows[position() gt 1]">
                  <xsl:variable name="row" select="."/>
                  <xsl:variable name="line" select="position() + 1"/>
                  <xsl:variable name="name" select="normalize-space(f:cell($row, $nameAt))"/>
                  <xsl:choose>
                     <xsl:when test="$name = ''">
                        <xsl:call-template name="config-warning"><xsl:with-param name="text"><xsl:value-of select="$fileName"/>: row <xsl:value-of select="$line"/> has no <xsl:value-of select="$columns?name"/>, so it was left out.</xsl:with-param></xsl:call-template>
                     </xsl:when>
                     <xsl:when test="index-of($names, f:key($name))[1] lt position()">
                        <xsl:call-template name="config-warning"><xsl:with-param name="text"><xsl:value-of select="$fileName"/>: row <xsl:value-of select="$line"/> repeats the application "<xsl:value-of select="$name"/>", so it was left out (the first one is kept).</xsl:with-param></xsl:call-template>
                     </xsl:when>
                     <xsl:otherwise>
                        <application name="{$name}">
                           <xsl:for-each select="$attributes[map:contains($at, .)]">
                              <xsl:variable name="value" select="normalize-space(f:cell($row, $at(current())))"/>
                              <xsl:if test="$value != ''">
                                 <xsl:attribute name="{.}" select="$value"/>
                              </xsl:if>
                           </xsl:for-each>
                           <shortDescription><xsl:value-of select="normalize-space(f:cell($row, $at?shortDescription))"/></shortDescription>
                           <fullDescription><xsl:value-of select="normalize-space(f:cell($row, $at?fullDescription))"/></fullDescription>
                           <xsl:variable name="used" select="for $k in map:keys($at) return $at($k)"/>
                           <xsl:for-each select="1 to count($header)">
                              <xsl:if test="not(. = $used) and $header[current()] != ''">
                                 <field name="{normalize-space($rows[1]?(current()))}"><xsl:value-of select="normalize-space(f:cell($row, .))"/></field>
                              </xsl:if>
                           </xsl:for-each>
                        </application>
                     </xsl:otherwise>
                  </xsl:choose>
               </xsl:for-each>
               <xsl:call-template name="config-note"><xsl:with-param name="text">Application referential: <xsl:value-of select="count($rows) - 1"/> rows read from <xsl:value-of select="$fileName"/>.</xsl:with-param></xsl:call-template>
            </xsl:otherwise>
         </xsl:choose>
      </applications>
   </xsl:template>

   <!-- A column name as compared: lower case, spaces collapsed -->
   <xsl:function name="f:key" as="xs:string">
      <xsl:param name="text"/>
      <xsl:sequence select="lower-case(normalize-space(string($text)))"/>
   </xsl:function>

   <!-- A row's value at a column (1-based), or '' when the row is shorter -->
   <xsl:function name="f:cell" as="xs:string">
      <xsl:param name="row" as="array(xs:string)"/>
      <xsl:param name="at" as="xs:integer?"/>
      <xsl:sequence select="if (exists($at) and $at le array:size($row)) then $row($at) else ''" xmlns:array="http://www.w3.org/2005/xpath-functions/array"/>
   </xsl:function>

   <!--
     The CSV's rows, each an array of its values: a value is quoted ("...", "" for a quote,
     separators and line breaks kept) or plain; rows end at line breaks outside quotes.
   -->
   <xsl:function name="f:rows" as="array(xs:string)*">
      <xsl:param name="text" as="xs:string"/>
      <xsl:param name="separator" as="xs:string"/>
      <xsl:variable name="sep" select="if ($separator = '&#9;') then '\t' else $separator"/>
      <xsl:variable name="tokens" as="element()*">
         <xsl:analyze-string select="$text" regex="&quot;((?:[^&quot;]|&quot;&quot;)*)&quot;|\r\n|\n|\r|{$sep}|[^{$sep}&quot;\r\n]+">
            <xsl:matching-substring>
               <xsl:choose>
                  <xsl:when test="starts-with(., '&quot;')"><v><xsl:value-of select="replace(regex-group(1), '&quot;&quot;', '&quot;')"/></v></xsl:when>
                  <xsl:when test="matches(., '^[\r\n]+$')"><nl/></xsl:when>
                  <xsl:when test=". = $separator"><sep/></xsl:when>
                  <xsl:otherwise><v><xsl:value-of select="."/></v></xsl:otherwise>
               </xsl:choose>
            </xsl:matching-substring>
            <!-- a stray quote: kept as written -->
            <xsl:non-matching-substring><v><xsl:value-of select="."/></v></xsl:non-matching-substring>
         </xsl:analyze-string>
      </xsl:variable>
      <xsl:iterate select="$tokens">
         <xsl:param name="field" as="xs:string" select="''"/>
         <xsl:param name="fields" as="xs:string*" select="()"/>
         <xsl:on-completion>
            <xsl:if test="exists($fields) or $field != ''">
               <xsl:sequence select="array{ $fields, $field }"/>
            </xsl:if>
         </xsl:on-completion>
         <xsl:choose>
            <xsl:when test="self::v">
               <xsl:next-iteration><xsl:with-param name="field" select="$field || string(.)"/><xsl:with-param name="fields" select="$fields"/></xsl:next-iteration>
            </xsl:when>
            <xsl:when test="self::sep">
               <xsl:next-iteration><xsl:with-param name="field" select="''"/><xsl:with-param name="fields" select="($fields, $field)"/></xsl:next-iteration>
            </xsl:when>
            <xsl:otherwise>
               <xsl:sequence select="array{ $fields, $field }"/>
               <xsl:next-iteration><xsl:with-param name="field" select="''"/><xsl:with-param name="fields" select="()"/></xsl:next-iteration>
            </xsl:otherwise>
         </xsl:choose>
      </xsl:iterate>
   </xsl:function>
</xsl:stylesheet>
